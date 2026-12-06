package com.aneto.authService.service.impl;

import com.aneto.authService.dto.request.VaultEntryRequest;
import com.aneto.authService.dto.response.VaultEntryResponse;
import com.aneto.authService.enums.UserRole;
import com.aneto.authService.exception.ResourceNotFoundException;
import com.aneto.authService.models.PasswordVaultEntry;
import com.aneto.authService.models.Users;
import com.aneto.authService.repository.PasswordVaultRepository;
import com.aneto.authService.repository.UsersRepository;
import com.aneto.authService.security.VaultCryptoUtil;
import com.aneto.authService.service.PasswordVaultService;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class PasswordVaultServiceImpl implements PasswordVaultService {

    private static final String GROUP_NAME = "Dashboards";
    private static final String SUBMODULE_KEY = "Dashboards:Cofre de Senhas";

    private static final Set<String> DIRECT_VAULT_ALIASES = Set.of(
            "DASHBOARDS:COFRE_DE_SENHAS",
            "DASHBOARDS:COFRE_SENHAS",
            "COFRE_DE_SENHAS",
            "COFRE_SENHAS",
            "PASSWORD_VAULT",
            "PASSWORDVAULT",
            "VAULT",
            "SUITE_COMPLETA",
            "DASHBOARDS_UTILIDADES",
            "PRO_MENSAL",
            "PRO_ANUAL",
            "PROACT_ALL_IN_ONE"
    );

    private final PasswordVaultRepository vaultRepository;
    private final UsersRepository usersRepository;
    private final VaultCryptoUtil cryptoUtil;
    private final RestClient billingRestClient;

    public PasswordVaultServiceImpl(
            PasswordVaultRepository vaultRepository,
            UsersRepository usersRepository,
            VaultCryptoUtil cryptoUtil,
            @Value("${billing.service.url:http://localhost:8084}") String billingServiceUrl
    ) {
        this.vaultRepository = vaultRepository;
        this.usersRepository = usersRepository;
        this.cryptoUtil = cryptoUtil;
        this.billingRestClient = RestClient.builder()
                .baseUrl(billingServiceUrl)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private String normalizeToken(String raw) {
        if (raw == null) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return withoutAccents
                .toUpperCase(Locale.ROOT)
                .replaceAll("\\s*:\\s*", ":")
                .replaceAll("[\\s-]+", "_");
    }

    private boolean hasActiveVaultSubscription(Users user) {
        if (user == null || user.getPublicId() == null) {
            return false;
        }

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> sub = billingRestClient.get()
                    .uri("/api/v1/billing/subscription/{publicId}", user.getPublicId())
                    .retrieve()
                    .body(Map.class);

            if (sub == null) {
                return false;
            }

            boolean hasSubscription = Boolean.TRUE.equals(sub.get("hasSubscription"));
            String status = Objects.toString(sub.get("status"), "").trim().toUpperCase(Locale.ROOT);
            boolean activeStatus = hasSubscription || "ACTIVE".equals(status) || "TRIALING".equals(status);
            if (!activeStatus) {
                return false;
            }

            List<String> candidateCodes = new ArrayList<>();
            Object moduleCode = sub.get("moduleCode");
            if (moduleCode instanceof String s && !s.isBlank()) {
                candidateCodes.add(s);
            }
            Object planCode = sub.get("planCode");
            if (planCode instanceof String s && !s.isBlank()) {
                candidateCodes.add(s);
            }
            Object activeModuleCodes = sub.get("activeModuleCodes");
            if (activeModuleCodes instanceof Collection<?> col) {
                for (Object item : col) {
                    if (item instanceof String s && !s.isBlank()) {
                        candidateCodes.add(s);
                    }
                }
            }

            return candidateCodes.stream()
                    .map(this::normalizeToken)
                    .anyMatch(DIRECT_VAULT_ALIASES::contains);
        } catch (Exception ex) {
            log.warn("Não foi possível consultar subscrição no billing-service para {}: {}",
                    user.getUsername(), ex.getMessage());
            return false;
        }
    }

    private Users resolveUser(String principalName) {
        if (principalName == null || principalName.isBlank()) {
            throw new ResourceNotFoundException("Utilizador não encontrado.");
        }

        String trimmed = principalName.trim();

        Optional<Users> byUsername = usersRepository.findByUsername(trimmed.toLowerCase(Locale.ROOT));
        if (byUsername.isPresent()) {
            return byUsername.get();
        }

        try {
            UUID publicId = UUID.fromString(trimmed);
            Optional<Users> byPublicId = usersRepository.findByPublicId(publicId);
            if (byPublicId.isPresent()) {
                return byPublicId.get();
            }
        } catch (IllegalArgumentException ignored) {
            // Não é um UUID válido; tenta por email
        }

        return usersRepository.findByEmailIgnoreCase(trimmed)
                .orElseThrow(() -> new ResourceNotFoundException("Utilizador não encontrado."));
    }

    private Users assertVaultPermission(String principalName) {
        Users user = resolveUser(principalName);

        if (user.getRole() == UserRole.ADMIN) {
            return user;
        }

        List<String> modules = user.getAllowedModules();
        boolean hasExplicitSubmodule = modules != null && modules.stream()
                .filter(m -> m != null && !m.isBlank())
                .anyMatch(m -> m.trim().equalsIgnoreCase(SUBMODULE_KEY)
                        || DIRECT_VAULT_ALIASES.contains(normalizeToken(m)));

        boolean hasAnyGranularDashboard = modules != null && modules.stream()
                .filter(m -> m != null && !m.isBlank())
                .anyMatch(m -> m.trim().startsWith(GROUP_NAME + ":"));

        boolean hasLegacyGroup = !hasAnyGranularDashboard && modules != null && modules.stream()
                .filter(m -> m != null && !m.isBlank())
                .anyMatch(m -> m.trim().equalsIgnoreCase(GROUP_NAME));

        if (hasExplicitSubmodule || hasLegacyGroup || hasActiveVaultSubscription(user)) {
            return user;
        }

        throw new AccessDeniedException("Acesso ao Cofre de Senhas não atribuído.");
    }
    private VaultEntryResponse toResponse(PasswordVaultEntry entity) {
        return new VaultEntryResponse(
                entity.getPublicId(),
                entity.getTitle(),
                entity.getCategory(),
                entity.getAccountUsername(),
                cryptoUtil.decrypt(entity.getEncryptedPassword()),
                entity.getUrl(),
                entity.getNotes(),
                entity.isFavorite(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    @Override
    public List<VaultEntryResponse> listMyEntries(String username) {
        Users user = assertVaultPermission(username);
        return vaultRepository
                .findAllByOwnerUsernameIgnoreCaseOrderByFavoriteDescUpdatedAtDesc(user.getUsername())
                .stream()
                .map(this::toResponse)
                .toList();
    }
    @Override
    @Transactional
    public VaultEntryResponse createEntry(String username, VaultEntryRequest request) {
        Users user = assertVaultPermission(username);

        PasswordVaultEntry entry = new PasswordVaultEntry();
        entry.setOwnerUsername(user.getUsername());
        entry.setTitle(request.title().trim());
        entry.setCategory(request.category() != null && !request.category().isBlank()
                ? request.category().trim()
                : "Geral");
        entry.setAccountUsername(request.accountUsername() != null ? request.accountUsername().trim() : null);
        entry.setEncryptedPassword(cryptoUtil.encrypt(request.password()));
        entry.setUrl(request.url() != null ? request.url().trim() : null);
        entry.setNotes(request.notes() != null ? request.notes().trim() : null);
        entry.setFavorite(Boolean.TRUE.equals(request.favorite()));

        PasswordVaultEntry saved = vaultRepository.saveAndFlush(entry);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public VaultEntryResponse updateEntry(String username, UUID publicId, VaultEntryRequest request) {
        assertVaultPermission(username);

        PasswordVaultEntry entry = vaultRepository
                .findByPublicIdAndOwnerUsernameIgnoreCase(publicId, username)
                .orElseThrow(() -> new ResourceNotFoundException("Entrada do cofre não encontrada."));

        entry.setTitle(request.title().trim());
        entry.setCategory(request.category() != null && !request.category().isBlank()
                ? request.category().trim()
                : "Geral");
        entry.setAccountUsername(request.accountUsername() != null ? request.accountUsername().trim() : null);
        entry.setEncryptedPassword(cryptoUtil.encrypt(request.password()));
        entry.setUrl(request.url() != null ? request.url().trim() : null);
        entry.setNotes(request.notes() != null ? request.notes().trim() : null);
        if (request.favorite() != null) {
            entry.setFavorite(request.favorite());
        }
        entry.setUpdatedAt(LocalDateTime.now());

        PasswordVaultEntry saved = vaultRepository.saveAndFlush(entry);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public VaultEntryResponse toggleFavorite(String username, UUID publicId) {
        assertVaultPermission(username);

        PasswordVaultEntry entry = vaultRepository
                .findByPublicIdAndOwnerUsernameIgnoreCase(publicId, username)
                .orElseThrow(() -> new ResourceNotFoundException("Entrada do cofre não encontrada."));

        entry.setFavorite(!entry.isFavorite());
        entry.setUpdatedAt(LocalDateTime.now());
        return toResponse(vaultRepository.saveAndFlush(entry));
    }

    @Override
    @Transactional
    public void deleteEntry(String username, UUID publicId) {
        assertVaultPermission(username);

        PasswordVaultEntry entry = vaultRepository
                .findByPublicIdAndOwnerUsernameIgnoreCase(publicId, username)
                .orElseThrow(() -> new ResourceNotFoundException("Entrada do cofre não encontrada."));

        vaultRepository.delete(entry);
    }
}