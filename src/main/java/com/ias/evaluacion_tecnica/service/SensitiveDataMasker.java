package com.ias.evaluacion_tecnica.service;

public final class SensitiveDataMasker {

    private static final int VISIBLE_DIGITS = 4;

    private SensitiveDataMasker() {
    }

    public static String mask(String value) {
        if (value == null || value.isEmpty()) {
            return "****";
        }
        if (value.length() <= VISIBLE_DIGITS) {
            return "*".repeat(value.length());
        }
        return "*".repeat(value.length() - VISIBLE_DIGITS) + value.substring(value.length() - VISIBLE_DIGITS);
    }
}
