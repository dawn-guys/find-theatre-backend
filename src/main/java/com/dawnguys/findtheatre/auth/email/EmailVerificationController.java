package com.dawnguys.findtheatre.auth.email;

import com.dawnguys.findtheatre.auth.email.dto.EmailSendRequest;
import com.dawnguys.findtheatre.auth.email.dto.EmailSendResponse;
import com.dawnguys.findtheatre.auth.email.dto.EmailVerifyRequest;
import com.dawnguys.findtheatre.user.UserService;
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
    private final UserService userService;

    @Operation(summary = "인증코드 발송")
    @PostMapping("/send")
    public ResponseEntity<EmailSendResponse> sendCode(@Valid @RequestBody EmailSendRequest request,
            HttpServletRequest httpRequest) {
        // 메일 발송 여부와 무관하게 IP 어뷰징 제한은 항상 먼저 적용한다.
        emailVerificationService.admitAttempt(httpRequest.getRemoteAddr());

        boolean emailExists = userService.existsByEmail(request.email());

        // 회원가입인데 이미 가입된 이메일 / 비번재설정인데 가입 안 된 이메일 -> 메일 발송 자체를 생략
        boolean shouldSend = switch (request.purpose()) {
            case SIGNUP -> !emailExists;
            case PASSWORD_RESET -> emailExists;
        };

        if (!shouldSend) {
            return ResponseEntity.ok(new EmailSendResponse(0, emailExists, false));
        }

        long expirationSeconds = emailVerificationService.issueCode(request.email());
        return ResponseEntity.ok(new EmailSendResponse(expirationSeconds, emailExists, true));
    }

    @Operation(summary = "인증코드 확인")
    @PostMapping("/verify")
    public ResponseEntity<Void> verifyCode(@Valid @RequestBody EmailVerifyRequest request) {
        emailVerificationService.verifyCode(request.email(), request.code());
        return ResponseEntity.noContent().build();
    }
}