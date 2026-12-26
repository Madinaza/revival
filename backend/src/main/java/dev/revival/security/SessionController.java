package dev.revival.security;

import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SessionController {
    record Session(String username, boolean guest, boolean guestsWelcome) {}

    private final boolean guestsWelcome;

    SessionController(@Value("${revival.demo.guest}") boolean guestsWelcome) {
        this.guestsWelcome = guestsWelcome;
    }

    /** Open to everyone: tells the admin page whether to show the sign-in form, and sets the CSRF cookie. */
    @GetMapping("/api/session")
    Session session(Principal who) {
        return new Session(who == null ? null : who.getName(), Guest.isLooking(), guestsWelcome);
    }
}
