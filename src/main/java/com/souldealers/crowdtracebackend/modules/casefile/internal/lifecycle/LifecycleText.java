package com.souldealers.crowdtracebackend.modules.casefile.internal.lifecycle;

import com.souldealers.crowdtracebackend.shared.ValidationException;

/** Normalizes and bounds required user-provided lifecycle text. */
public final class LifecycleText {
    static final int MAX_LENGTH = 2000;

    private LifecycleText() { }

    public static String normalize(String value, String label) {
        return normalize(value, label, MAX_LENGTH);
    }

    public static String normalize(String value, String label, int maxLength) {
        String stripped = value == null ? null : stripUnicodeSpace(value);
        if (stripped == null || stripped.isEmpty()) {
            throw new ValidationException(label + " is required");
        }
        if (stripped.length() > maxLength) {
            throw new ValidationException(label + " must be at most " + maxLength + " characters");
        }
        return stripped;
    }

    private static String stripUnicodeSpace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end) {
            int codePoint = value.codePointAt(start);
            if (!isSpace(codePoint)) break;
            start += Character.charCount(codePoint);
        }
        while (start < end) {
            int codePoint = value.codePointBefore(end);
            if (!isSpace(codePoint)) break;
            end -= Character.charCount(codePoint);
        }
        return value.substring(start, end);
    }

    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
