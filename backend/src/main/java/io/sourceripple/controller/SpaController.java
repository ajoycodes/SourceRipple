package io.sourceripple.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

// Sends React page routes like /projects/123 to index.html, so deep links and page refreshes work.
@Controller
public class SpaController {

    private static final Set<String> RESERVED_FIRST_SEGMENTS = Set.of(
            "api", "actuator", "v3", "swagger-ui", "internal", "mcp", "demo", "assets", "error");

    private static final String FIRST_SEGMENT =
            "{segment:^(?!api$|actuator$|v3$|swagger-ui$|internal$|mcp$|demo$|assets$|error$)[^.]*$}";

    @GetMapping({"/" + FIRST_SEGMENT, "/" + FIRST_SEGMENT + "/**"})
    public String forwardToIndex(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        if (!isSpaPage(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        return "forward:/index.html";
    }

    // Also used by SecurityConfig, so these pages load without a login.
    public static boolean isSpaPage(String path) {
        if (path == null || path.isEmpty() || path.charAt(0) != '/') {
            return false;
        }

        String trimmed = path.substring(1);
        if (trimmed.isEmpty()) {
            return true;
        }
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }

        String[] segments = trimmed.split("/", -1);
        if (RESERVED_FIRST_SEGMENTS.contains(segments[0])) {
            return false;
        }

        for (String segment : segments) {
            if (segment.isEmpty()) {
                return false;
            }
        }

        return !segments[segments.length - 1].contains(".");
    }
}
