package com.aireviewer.scm;

import com.aireviewer.common.crypto.CryptoService;
import com.aireviewer.common.enums.ConnectionStatus;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.Platform;
import com.aireviewer.domain.UserConnection;
import com.aireviewer.domain.repository.PlatformRepository;
import com.aireviewer.domain.repository.UserConnectionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Builds an {@link ScmClient} for a token. User actions (listing, posting comments) use the acting
 * user's own connection; background work uses the connection the repo was added with.
 */
@Component
@RequiredArgsConstructor
public class ScmClientFactory {

    private final PlatformRepository platformRepository;
    private final UserConnectionRepository connectionRepository;
    private final CryptoService cryptoService;
    private final ObjectMapper objectMapper;

    public ScmClient forConnection(UserConnection connection) {
        if (connection.getStatus() == ConnectionStatus.REVOKED) {
            throw ApiException.forbidden("The platform connection was revoked; sign in again");
        }
        Platform platform = platformRepository.findById(connection.getPlatformId())
                .orElseThrow(() -> ApiException.notFound("Platform"));
        if (!platform.isEnabled()) {
            throw ApiException.badRequest("Platform " + platform.getName() + " is disabled");
        }
        String token = cryptoService.decrypt(connection.getAccessTokenEnc());
        switch (platform.getType()) {
            case GITHUB:
                return new GitHubClient(platform.getApiUrl(), token, objectMapper);
            default:
                throw ApiException.badRequest("Platform type " + platform.getType() + " is not supported yet");
        }
    }

    public ScmClient forUser(Long userId, Long platformId) {
        UserConnection c = connectionRepository.findByUserIdAndPlatformId(userId, platformId)
                .orElseThrow(() -> ApiException.forbidden("Connect your account on this platform first (sign in with it)"));
        return forConnection(c);
    }

    public ScmClient forRepo(CodeRepo repo) {
        if (repo.getConnectionId() == null) {
            throw ApiException.badRequest("Repo " + repo.getFullName() + " needs to be reconnected by a member");
        }
        UserConnection c = connectionRepository.findById(repo.getConnectionId())
                .orElseThrow(() -> ApiException.badRequest("Repo connection missing; reconnect the repo"));
        return forConnection(c);
    }

    /** The acting user's connection when they have one on the repo's platform, else the repo's connection. */
    public ScmClient forUserOrRepo(Long userId, CodeRepo repo) {
        return connectionRepository.findByUserIdAndPlatformId(userId, repo.getPlatformId())
                .map(this::forConnection)
                .orElseGet(() -> forRepo(repo));
    }
}
