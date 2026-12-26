package com.aireviewer.security;

import com.aireviewer.common.crypto.CryptoService;
import com.aireviewer.domain.Platform;
import com.aireviewer.domain.repository.PlatformRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.stereotype.Component;

/**
 * OAuth client registrations come from the platforms table (managed in the admin console),
 * so adding a platform needs no restart. The registration id is the platform id:
 * callback URL = {baseUrl}/login/oauth2/code/{platformId}.
 */
@Component
@RequiredArgsConstructor
public class DbClientRegistrationRepository implements ClientRegistrationRepository {

    private final PlatformRepository platformRepository;
    private final CryptoService cryptoService;

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        Long id;
        try {
            id = Long.valueOf(registrationId);
        } catch (NumberFormatException e) {
            return null;
        }
        return platformRepository.findById(id)
                .filter(p -> p.isEnabled() && p.isLoginEnabled())
                .map(this::toRegistration)
                .orElse(null);
    }

    private ClientRegistration toRegistration(Platform p) {
        String web = trimSlash(p.getWebUrl());
        String api = trimSlash(p.getApiUrl());
        return ClientRegistration.withRegistrationId(String.valueOf(p.getId()))
                .clientId(p.getOauthClientId())
                .clientSecret(cryptoService.decrypt(p.getOauthClientSecretEnc()))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope(p.getOauthScopes().split("[,\\s]+"))
                .authorizationUri(web + "/login/oauth/authorize")
                .tokenUri(web + "/login/oauth/access_token")
                .userInfoUri(api + "/user")
                .userNameAttributeName("id")
                .clientName(p.getName())
                .build();
    }

    private static String trimSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
