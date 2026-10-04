package com.dawnguys.findtheatre.auth.email.dto;

public record EmailSendResponse(
                long expirationSeconds,
                boolean emailExists,
                boolean sent) {
}