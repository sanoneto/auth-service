package com.aneto.authService.controller;

import com.aneto.authService.dto.request.ProjectRequest;
import com.aneto.authService.dto.response.ProjectResponse;
import com.aneto.authService.service.ProjectorsService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/projects")
@RequiredArgsConstructor
public class ProjectController {

    private static final String X_USER_NAME = "X-User-Name";

    private final ProjectorsService projectService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'USER', 'ESTAGIARIO', 'ESTAGIÁRIO')")
    public ResponseEntity<ProjectResponse> saveProjeto(
            @RequestBody @Valid ProjectRequest projectRequest,
            @RequestHeader(value = X_USER_NAME, required = false) String authUsername,
            Authentication authentication) {
        validateOwnerOrAdmin(projectRequest.username(), authUsername, authentication);
        ProjectResponse response = projectService.saveProjets(projectRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'USER', 'ESTAGIARIO', 'ESTAGIÁRIO')")
    public ResponseEntity<List<ProjectResponse>> getListProjetos(
            @RequestParam String username,
            @RequestHeader(value = X_USER_NAME, required = false) String authUsername,
            Authentication authentication) {
        validateOwnerOrAdmin(username, authUsername, authentication);
        List<ProjectResponse> projects = projectService.findAllByUsername(username);
        return ResponseEntity.ok(projects);
    }

    @GetMapping("/{username}/{projectName}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'USER', 'ESTAGIARIO', 'ESTAGIÁRIO')")
    public ResponseEntity<ProjectResponse> getProjectByName(
            @PathVariable String username,
            @PathVariable String projectName,
            @RequestHeader(value = X_USER_NAME, required = false) String authUsername,
            Authentication authentication) {
        validateOwnerOrAdmin(username, authUsername, authentication);
        ProjectResponse project = projectService.findByUsernameAndProjectName(username, projectName);
        return ResponseEntity.ok(project);
    }

    @Operation(summary = "Atualiza um projeto existente")
    @PutMapping("/{username}/{projectName}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'USER', 'ESTAGIARIO', 'ESTAGIÁRIO')")
    public ResponseEntity<ProjectResponse> updateProject(
            @PathVariable String username,
            @PathVariable String projectName,
            @RequestBody @Valid ProjectRequest projectRequest,
            @RequestHeader(value = X_USER_NAME, required = false) String authUsername,
            Authentication authentication) {
        validateOwnerOrAdmin(username, authUsername, authentication);
        ProjectResponse response = projectService.updateProject(username, projectName, projectRequest);
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Remove um projeto")
    @DeleteMapping("/{username}/{projectName}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'USER', 'ESTAGIARIO', 'ESTAGIÁRIO')")
    public ResponseEntity<Void> deleteProject(
            @PathVariable String username,
            @PathVariable String projectName,
            @RequestHeader(value = X_USER_NAME, required = false) String authUsername,
            Authentication authentication) {
        validateOwnerOrAdmin(username, authUsername, authentication);
        projectService.deleteProject(username, projectName);
        return ResponseEntity.noContent().build();
    }

    private void validateOwnerOrAdmin(String requestedUsername, String authUsername, Authentication authentication) {
        boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return;
        }

        String effectiveUser = (authUsername != null && !authUsername.isBlank())
                ? authUsername.trim()
                : (authentication != null ? authentication.getName() : null);

        if (effectiveUser == null || !effectiveUser.equalsIgnoreCase(requestedUsername)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Acesso negado para este utilizador.");
        }
    }
}