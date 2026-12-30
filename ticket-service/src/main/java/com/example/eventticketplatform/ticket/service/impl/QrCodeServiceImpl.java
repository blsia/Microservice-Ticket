package com.example.eventticketplatform.ticket.service.impl;

import com.example.eventticketplatform.common.exception.BadRequestException;
import com.example.eventticketplatform.ticket.domain.QrCode;
import com.example.eventticketplatform.ticket.domain.QrCodeStatus;
import com.example.eventticketplatform.ticket.domain.Ticket;
import com.example.eventticketplatform.ticket.repository.QrCodeRepository;
import com.example.eventticketplatform.ticket.service.QrCodeService;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
public class QrCodeServiceImpl implements QrCodeService {
    public QrCodeServiceImpl(QrCodeRepository qrCodeRepository) {
        this.qrCodeRepository = qrCodeRepository;
    }
    private static final int QR_HEIGHT = 300;
    private static final int QR_WIDTH = 300;
    private final QrCodeRepository qrCodeRepository;

    @Override
    public Optional<byte[]> getQrCodeImageByTicketId(UUID ticketId) {
        return qrCodeRepository.findByTicketIdAndStatus(ticketId, QrCodeStatus.ACTIVE)
                .map(QrCode::getValue)
                .map(Base64.getDecoder()::decode);
    }

    @Override
    public QrCode generateQrCode(Ticket ticket) {
        try {
            UUID uniqueId = UUID.randomUUID();
            String qrCodeImage = generateQrCodeImage(uniqueId);
            QrCode qrCode = new QrCode();
            qrCode.setId(uniqueId);
            qrCode.setStatus(QrCodeStatus.ACTIVE);
            qrCode.setValue(qrCodeImage);
            qrCode.setTicket(ticket);
            return qrCodeRepository.saveAndFlush(qrCode);
        } catch (IOException | WriterException ex) {
            throw new BadRequestException("Failed to generate QrCode: " + ex.getMessage());
        }
    }

    private String generateQrCodeImage(UUID uniqueId) throws WriterException, IOException {
        QRCodeWriter qrCodeWriter = new QRCodeWriter();
        BitMatrix bitMatrix = qrCodeWriter.encode(uniqueId.toString(), BarcodeFormat.QR_CODE, QR_WIDTH, QR_HEIGHT);
        BufferedImage qrCodeImage = MatrixToImageWriter.toBufferedImage(bitMatrix);
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(qrCodeImage, "PNG", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        }
    }
}
