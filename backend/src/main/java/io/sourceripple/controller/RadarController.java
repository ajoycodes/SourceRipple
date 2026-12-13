package io.sourceripple.controller;

import io.sourceripple.dto.radar.RadarResponse;
import io.sourceripple.service.radar.RadarService;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public")
public class RadarController {

    private final RadarService radar;

    public RadarController(RadarService radar) {
        this.radar = radar;
    }

    /** Open to everyone: what the radar has detected on real vendor pages. */
    @GetMapping("/radar")
    public ResponseEntity<RadarResponse> radar() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic())
                .body(radar.overview());
    }
}
