package com.aireviewer.web;

import com.aireviewer.platform.PlatformService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicController {

    private final PlatformService platformService;

    /** Sign-in buttons on the client's landing page. */
    @GetMapping("/platforms")
    public List<Map<String, Object>> platforms() {
        return platformService.loginOptions();
    }

    /** The client runs on another origin and cannot read the CSRF cookie, so it asks for the token here. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }
}
