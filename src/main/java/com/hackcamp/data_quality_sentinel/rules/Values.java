package com.hackcamp.data_quality_sentinel.rules;

import java.math.BigDecimal;

/** This class will clean messy cell values the same way for every rule (e.g., "  42 " becomes "42"). */
public final class Values {

    private static final int MAX_NUMBER_LENGTH = 1_000;
    private static final int MAX_SHOWN_LENGTH = 50;

    private Values() {
    }

    /** Removes spaces, tabs, non-breaking spaces and a stray BOM at both ends. Null becomes "". */
    public static String clean(String value) {
        if (value == null) {
            return "";
        }
        return value.replace(' ', ' ').replace("﻿", "").strip();
    }

    public static boolean isEmpty(String value) {
        return clean(value).isEmpty();
    }

    /** Reads "1,200", " -5 " or "3.5" as a number, or returns null when it isn't one. */
    public static BigDecimal toNumber(String value) {
        String text = clean(value).replace(",", "");
        if (text.isEmpty() || text.length() > MAX_NUMBER_LENGTH) {
            return null;
        }
        try {
            BigDecimal number = new BigDecimal(text);
            // Huge exponents like 1e999999 are refused so they can't slow the server down.
            if (number.precision() > MAX_NUMBER_LENGTH || Math.abs((long) number.scale()) > MAX_NUMBER_LENGTH) {
                return null;
            }
            return number;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Makes a cell safe to put inside a message: no line breaks or control
     * characters, and at most 50 characters (e.g., a 5 MB cell can't flood the report).
     */
    public static String show(String value) {
        String text = clean(value);
        StringBuilder safe = new StringBuilder();
        text.codePoints()
                .map(c -> Character.isISOControl(c) ? ' ' : c)
                .limit(MAX_SHOWN_LENGTH + 1L)
                .forEach(safe::appendCodePoint);
        if (safe.codePointCount(0, safe.length()) > MAX_SHOWN_LENGTH) {
            int end = safe.offsetByCodePoints(0, MAX_SHOWN_LENGTH);
            return safe.substring(0, end) + "...";
        }
        return safe.toString();
    }
}
