package com.aireviewer.platform;

import com.aireviewer.common.enums.PlatformType;
import com.aireviewer.domain.repository.PlatformRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.logging.Level;
import java.util.logging.Logger;

/** Seeds the first GitHub platform from configuration when the platforms table is empty. */
@Component
@RequiredArgsConstructor
public class PlatformBootstrap implements ApplicationRunner {

    private static final Logger LOGGER = Logger.getLogger(PlatformBootstrap.class.getName());

    private final PlatformRepository platformRepository;
    private final PlatformService platformService;

    @Value("${app.bootstrap.github-client-id:}")
    private String clientId;
    @Value("${app.bootstrap.github-client-secret:}")
    private String clientSecret;
    @Value("${app.bootstrap.github-name:GitHub}")
    private String name;
    @Value("${app.bootstrap.github-web-url:https://github.com}")
    private String webUrl;
    @Value("${app.bootstrap.github-api-url:https://api.github.com}")
    private String apiUrl;

    @Override
    public void run(ApplicationArguments args) {
        if (platformRepository.count() > 0) {
            return;
        }
        if (clientId.isBlank() || clientSecret.isBlank()) {
            LOGGER.log(Level.WARNING, "No platform configured and {0} is empty: nobody can sign in yet.",
                    new String[]{"BOOTSTRAP_GITHUB_CLIENT_ID / BOOTSTRAP_GITHUB_CLIENT_SECRET"});
            return;
        }
        platformService.create(null, new PlatformService.PlatformRequest(
                PlatformType.GITHUB, name, webUrl, apiUrl, clientId, clientSecret, null, true, true));
        LOGGER.log(Level.INFO, "Seeded platform {0}", new String[]{name});
    }
}
