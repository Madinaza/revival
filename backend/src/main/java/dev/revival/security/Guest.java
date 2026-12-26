package dev.revival.security;

import org.springframework.security.core.context.SecurityContextHolder;

/** A guest may look at the front desk but sees no personal data and changes nothing. */
public final class Guest {
    static final String ROLE = "GUEST";

    private Guest() {}

    public static boolean isLooking() {
        var who = SecurityContextHolder.getContext().getAuthentication();
        return who != null && who.getAuthorities().stream().anyMatch(a -> ("ROLE_" + ROLE).equals(a.getAuthority()));
    }

    /** "Ada Lovelace" becomes "A. L.". */
    public static String name(String s) {
        var out = new StringBuilder();
        for (var part : s.strip().split("\\s+")) if (!part.isEmpty()) out.append(out.isEmpty() ? "" : " ").appendCodePoint(part.codePointAt(0)).append('.');
        return out.toString();
    }
}
