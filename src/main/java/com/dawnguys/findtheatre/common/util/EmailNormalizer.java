package com.dawnguys.findtheatre.common.util;

public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    public static String normalize(String email) {
        return email != null ? email.toLowerCase() : null;
    }
}