package eureka

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/url"
	"os"
	"strings"
	"sync"
	"time"
)

var errNotFound = errors.New("eureka: not found")

type resolveEntry struct {
	url       string
	expiresAt time.Time
}

// Client is a minimal Netflix Eureka REST client: register, heartbeat,
// deregister, and resolve other services by app name (a tiny replacement for
// Spring Cloud Netflix Eureka Client + Spring Cloud LoadBalancer).
type Client struct {
	baseURL    string
	appName    string // uppercase, e.g. EVENT-SERVICE
	instanceID string
	hostName   string
	ipAddr     string
	port       int

	httpClient *http.Client
	log        *slog.Logger

	resolveMu    sync.Mutex
	resolveCache map[string]resolveEntry
}

func New(baseURL, appName, instanceID string, port int, log *slog.Logger) *Client {
	host, _ := os.Hostname()
	return &Client{
		baseURL:      strings.TrimRight(baseURL, "/"),
		appName:      strings.ToUpper(appName),
		instanceID:   instanceID,
		hostName:     host,
		ipAddr:       detectIP(),
		port:         port,
		httpClient:   &http.Client{Timeout: 5 * time.Second},
		log:          log,
		resolveCache: make(map[string]resolveEntry),
	}
}

// Start registers the instance in the background (retrying until Eureka is
// reachable) and then sends a heartbeat every 30s until ctx is cancelled.
func (c *Client) Start(ctx context.Context) {
	go func() {
		for {
			if err := c.register(ctx); err == nil {
				c.log.Info("registered with eureka", "app", c.appName, "instanceId", c.instanceID, "eureka", c.baseURL)
				break
			} else {
				c.log.Warn("eureka registration failed; retrying", "error", err)
			}
			select {
			case <-ctx.Done():
				return
			case <-time.After(5 * time.Second):
			}
		}

		ticker := time.NewTicker(30 * time.Second)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				err := c.heartbeat(ctx)
				if errors.Is(err, errNotFound) {
					if rerr := c.register(ctx); rerr != nil {
						c.log.Warn("eureka re-registration failed", "error", rerr)
					}
				} else if err != nil {
					c.log.Warn("eureka heartbeat failed", "error", err)
				}
			}
		}
	}()
}

func (c *Client) Deregister(ctx context.Context) {
	endpoint := fmt.Sprintf("%s/apps/%s/%s", c.baseURL, c.appName, url.PathEscape(c.instanceID))
	req, err := http.NewRequestWithContext(ctx, http.MethodDelete, endpoint, nil)
	if err != nil {
		return
	}
	resp, err := c.httpClient.Do(req)
	if err != nil {
		c.log.Warn("eureka deregistration failed", "error", err)
		return
	}
	defer resp.Body.Close()
	c.log.Info("deregistered from eureka", "status", resp.StatusCode)
}

// Resolve returns the base URL (http://ip:port) of an UP instance of appName.
// Results are cached for 30 seconds.
func (c *Client) Resolve(ctx context.Context, appName string) (string, error) {
	name := strings.ToUpper(appName)

	c.resolveMu.Lock()
	if entry, ok := c.resolveCache[name]; ok && time.Now().Before(entry.expiresAt) {
		c.resolveMu.Unlock()
		return entry.url, nil
	}
	c.resolveMu.Unlock()

	endpoint := c.baseURL + "/apps/" + name
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return "", err
	}
	req.Header.Set("Accept", "application/json")
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return "", fmt.Errorf("eureka lookup %s: %w", name, err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("eureka lookup %s: status %d", name, resp.StatusCode)
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return "", err
	}
	baseURL, err := pickInstance(body)
	if err != nil {
		return "", fmt.Errorf("eureka lookup %s: %w", name, err)
	}

	c.resolveMu.Lock()
	c.resolveCache[name] = resolveEntry{url: baseURL, expiresAt: time.Now().Add(30 * time.Second)}
	c.resolveMu.Unlock()
	return baseURL, nil
}

// --- Eureka wire format ---

type portInfo struct {
	Value   int    `json:"$"`
	Enabled string `json:"@enabled"`
}

type leaseInfo struct {
	RenewalIntervalInSecs int `json:"renewalIntervalInSecs"`
	DurationInSecs        int `json:"durationInSecs"`
}

type dataCenterInfo struct {
	Class string `json:"@class"`
	Name  string `json:"name"`
}

type instance struct {
	InstanceID                    string            `json:"instanceId"`
	HostName                      string            `json:"hostName"`
	App                           string            `json:"app"`
	IPAddr                        string            `json:"ipAddr"`
	Status                        string            `json:"status"`
	OverriddenStatus              string            `json:"overriddenStatus"`
	Port                          portInfo          `json:"port"`
	SecurePort                    portInfo          `json:"securePort"`
	CountryID                     int               `json:"countryId"`
	DataCenterInfo                dataCenterInfo    `json:"dataCenterInfo"`
	LeaseInfo                     leaseInfo         `json:"leaseInfo"`
	Metadata                      map[string]string `json:"metadata"`
	HomePageURL                   string            `json:"homePageUrl"`
	StatusPageURL                 string            `json:"statusPageUrl"`
	HealthCheckURL                string            `json:"healthCheckUrl"`
	VIPAddress                    string            `json:"vipAddress"`
	SecureVIPAddress              string            `json:"secureVipAddress"`
	IsCoordinatingDiscoveryServer bool              `json:"isCoordinatingDiscoveryServer"`
	LastUpdatedTimestamp          int64             `json:"lastUpdatedTimestamp"`
	LastDirtyTimestamp            int64             `json:"lastDirtyTimestamp"`
	ActionType                    string            `json:"actionType"`
}

func (c *Client) register(ctx context.Context) error {
	now := time.Now().UnixMilli()
	base := fmt.Sprintf("http://%s:%d", c.ipAddr, c.port)
	payload := map[string]any{
		"instance": instance{
			InstanceID:       c.instanceID,
			HostName:         c.hostName,
			App:              c.appName,
			IPAddr:           c.ipAddr,
			Status:           "UP",
			OverriddenStatus: "UNKNOWN",
			Port:             portInfo{Value: c.port, Enabled: "true"},
			SecurePort:       portInfo{Value: 443, Enabled: "false"},
			CountryID:        1,
			DataCenterInfo: dataCenterInfo{
				Class: "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo",
				Name:  "MyOwn",
			},
			LeaseInfo:                     leaseInfo{RenewalIntervalInSecs: 30, DurationInSecs: 90},
			Metadata:                      map[string]string{"management.port": fmt.Sprintf("%d", c.port)},
			HomePageURL:                   base + "/",
			StatusPageURL:                 base + "/actuator/info",
			HealthCheckURL:                base + "/actuator/health",
			VIPAddress:                    strings.ToLower(c.appName),
			SecureVIPAddress:              strings.ToLower(c.appName),
			IsCoordinatingDiscoveryServer: false,
			LastUpdatedTimestamp:          now,
			LastDirtyTimestamp:            now,
			ActionType:                    "ADDED",
		},
	}
	body, err := json.Marshal(payload)
	if err != nil {
		return err
	}
	endpoint := fmt.Sprintf("%s/apps/%s", c.baseURL, c.appName)
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, bytes.NewReader(body))
	if err != nil {
		return err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Accept", "application/json")
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusNoContent && resp.StatusCode != http.StatusOK {
		msg, _ := io.ReadAll(io.LimitReader(resp.Body, 512))
		return fmt.Errorf("register status %d: %s", resp.StatusCode, strings.TrimSpace(string(msg)))
	}
	return nil
}

func (c *Client) heartbeat(ctx context.Context) error {
	endpoint := fmt.Sprintf("%s/apps/%s/%s", c.baseURL, c.appName, url.PathEscape(c.instanceID))
	req, err := http.NewRequestWithContext(ctx, http.MethodPut, endpoint, nil)
	if err != nil {
		return err
	}
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusNotFound {
		return errNotFound
	}
	if resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusNoContent {
		return fmt.Errorf("heartbeat status %d", resp.StatusCode)
	}
	return nil
}

type resolvedInstance struct {
	InstanceID string `json:"instanceId"`
	HostName   string `json:"hostName"`
	IPAddr     string `json:"ipAddr"`
	Status     string `json:"status"`
	Port       struct {
		Value   int    `json:"$"`
		Enabled string `json:"@enabled"`
	} `json:"port"`
}

func pickInstance(body []byte) (string, error) {
	var app struct {
		Application struct {
			Name     string          `json:"name"`
			Instance json.RawMessage `json:"instance"`
		} `json:"application"`
	}
	if err := json.Unmarshal(body, &app); err != nil {
		return "", err
	}
	raw := app.Application.Instance
	if len(raw) == 0 {
		return "", errors.New("no instances registered")
	}
	var instances []resolvedInstance
	if err := json.Unmarshal(raw, &instances); err != nil {
		// Eureka sometimes serializes a single instance as an object.
		var single resolvedInstance
		if err2 := json.Unmarshal(raw, &single); err2 != nil {
			return "", err
		}
		instances = []resolvedInstance{single}
	}
	for _, inst := range instances {
		if inst.Status != "UP" || inst.Port.Value <= 0 {
			continue
		}
		host := inst.IPAddr
		if host == "" {
			host = inst.HostName
		}
		if host == "" {
			continue
		}
		return fmt.Sprintf("http://%s:%d", host, inst.Port.Value), nil
	}
	return "", errors.New("no UP instances")
}

func detectIP() string {
	if ip := strings.TrimSpace(os.Getenv("EUREKA_INSTANCE_IP_ADDRESS")); ip != "" {
		return ip
	}
	addrs, err := net.InterfaceAddrs()
	if err != nil {
		return "127.0.0.1"
	}
	for _, addr := range addrs {
		if ipnet, ok := addr.(*net.IPNet); ok && !ipnet.IP.IsLoopback() && ipnet.IP.To4() != nil {
			return ipnet.IP.String()
		}
	}
	return "127.0.0.1"
}
