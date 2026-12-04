package com.aneto.authService.queue;

import com.aneto.authService.models.Users;
import com.aneto.authService.repository.UsersRepository;
import com.aneto.authService.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class BillingModuleAccessConsumer {

    private final AuthService authService;
    private final UsersRepository usersRepository;

    private static final Map<String, List<String>> MODULE_TO_GROUPS = Map.of(
            "AGENDA", List.of("Agenda"),
            "GESTAO_HORAS", List.of("Gestão de Horas"),
            "PLANOS_TREINOS", List.of("Planos e Treinos"),
            "DASHBOARDS_UTILIDADES", List.of("Dashboards"),
            "SUITE_COMPLETA", List.of("Dashboard", "Dashboards", "Gestão de Horas", "Planos e Treinos", "Suporte", "Agenda")
    );

    @RabbitListener(queues = "billing.module.access.queue")
    public void onModuleAccessEvent(Map<String, Object> payload) {
        if (payload == null) return;

        Object rawPublicId = payload.get("userPublicId");
        Object rawUsername = payload.get("username");
        Object rawModuleCode = payload.get("moduleCode");
        boolean granted = Boolean.TRUE.equals(payload.get("granted"));

        String moduleCode = rawModuleCode != null ? String.valueOf(rawModuleCode).trim().toUpperCase() : "";
        if (moduleCode.isBlank()) {
            log.warn("Evento billing.module.access sem moduleCode: {}", payload);
            return;
        }

        Optional<Users> userOpt = Optional.empty();
        if (rawPublicId != null && !String.valueOf(rawPublicId).isBlank()) {
            try {
                userOpt = usersRepository.findByPublicId(UUID.fromString(String.valueOf(rawPublicId)));
            } catch (IllegalArgumentException ignored) {
                log.warn("userPublicId inválido no evento billing.module.access: {}", rawPublicId);
            }
        }
        if (userOpt.isEmpty() && rawUsername != null && !String.valueOf(rawUsername).isBlank()) {
            userOpt = usersRepository.findByUsername(String.valueOf(rawUsername));
        }

        if (userOpt.isEmpty()) {
            log.warn("Utilizador não encontrado para evento billing.module.access: {}", payload);
            return;
        }

        Users user = userOpt.get();
        Set<String> updatedModules = new LinkedHashSet<>(
                user.getAllowedModules() != null ? user.getAllowedModules() : List.of()
        );

        List<String> targetGroups = MODULE_TO_GROUPS.getOrDefault(moduleCode, List.of(moduleCode));
        if (granted) {
            updatedModules.addAll(targetGroups);
        } else {
            updatedModules.removeAll(targetGroups);
        }

        authService.atualizarPermissoesUtilizador(
                user.getPublicId().toString(),
                new ArrayList<>(updatedModules)
        );
        log.info("Permissões atualizadas via RabbitMQ para {} [module={}, granted={}] -> {}",
                user.getUsername(), moduleCode, granted, updatedModules);
    }
}