package dev.revival.security;

import jakarta.servlet.http.*;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

/** Only exists where the demo is switched on. */
@RestController
@ConditionalOnBooleanProperty("revival.demo.guest")
class GuestController {
    @PostMapping("/api/guest")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enter(HttpServletRequest req, HttpServletResponse res) {
        // A new session, so that neither a fixed id nor an earlier sign-in carries over.
        var old = req.getSession(false);
        if (old != null) old.invalidate();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("guest", null, List.of(new SimpleGrantedAuthority("ROLE_" + Guest.ROLE))));
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, req, res);
    }
}
