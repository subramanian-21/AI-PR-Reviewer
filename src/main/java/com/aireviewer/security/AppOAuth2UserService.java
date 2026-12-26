package com.aireviewer.security;

import com.aireviewer.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class AppOAuth2UserService extends DefaultOAuth2UserService {

    private final LoginService loginService;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User raw = super.loadUser(request);
        Map<String, Object> a = raw.getAttributes();
        Long platformId = Long.valueOf(request.getClientRegistration().getRegistrationId());
        String login = str(a.get("login"));
        LoginService.LoginProfile profile = new LoginService.LoginProfile(
                platformId, str(a.get("id")), login, str(a.get("name")), str(a.get("email")), str(a.get("avatar_url")),
                request.getAccessToken().getTokenValue());
        try {
            User user = loginService.onLogin(profile);
            return new AppPrincipal(user.getId(), platformId, login, user.isSystemAdmin());
        } catch (IllegalStateException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("account_disabled"), e.getMessage());
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
