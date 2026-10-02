package com.dawnguys.findtheatre.auth.oauth;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/oauth")
@RequiredArgsConstructor
public class OAuth2ErrorController {

    private final OAuth2ErrorService oAuth2ErrorService;

    @GetMapping("/error")
    public ResponseEntity<OAuth2ErrorService.OAuth2ErrorDetail> getOAuthError(
            @RequestParam("code") String code) {
        OAuth2ErrorService.OAuth2ErrorDetail detail = oAuth2ErrorService.consume(code);
        if (detail == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(detail);
    }
}