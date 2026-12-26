package com.aireviewer.web;

import com.aireviewer.platform.PlatformService;
import lombok.RequiredArgsConstructor;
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

    /** Sign-in buttons on the landing page. */
    @GetMapping("/platforms")
    public List<Map<String, Object>> platforms() {
        return platformService.loginOptions();
    }
}
