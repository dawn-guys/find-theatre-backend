package com.dawnguys.findtheatre.auth.email;

import com.dawnguys.findtheatre.auth.email.dto.EmailSendRequest;
import com.dawnguys.findtheatre.auth.email.dto.EmailSendResponse;
import com.dawnguys.findtheatre.auth.email.dto.EmailVerifyRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Email", description = "이메일 인증 API")
@RestController
@RequestMapping("/api/email")
@RequiredArgsConstructor
public class EmailVerificationController {

    private final EmailVerificationService emailVerificationService;

    @Operation(summary = "인증코드 발송")
    @PostMapping("/send")
    public ResponseEntity<EmailSendResponse> sendCode(@Valid @RequestBody EmailSendRequest request,
            HttpServletRequest httpRequest) {
        long expirationSeconds = emailVerificationService.sendCode(request.email(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(new EmailSendResponse(expirationSeconds));
    }

    @Operation(summary = "인증코드 확인")
    @PostMapping("/verify")
    public ResponseEntity<Void> verifyCode(@Valid @RequestBody EmailVerifyRequest request) {
        emailVerificationService.verifyCode(request.email(), request.code());
        return ResponseEntity.noContent().build();
    }
}