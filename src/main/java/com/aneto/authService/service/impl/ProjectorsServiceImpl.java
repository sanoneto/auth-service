package com.aneto.authService.service.impl;

import com.aneto.authService.dto.request.ProjectRequest;
import com.aneto.authService.dto.response.ProjectResponse;
import com.aneto.authService.exception.ResourceNotFoundException;
import com.aneto.authService.mapper.RequestMapper;
import com.aneto.authService.models.ProjectId;
import com.aneto.authService.models.Projects;
import com.aneto.authService.models.Users;
import com.aneto.authService.repository.ProjectsRepository;
import com.aneto.authService.repository.UsersRepository;
import com.aneto.authService.service.ProjectorsService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectorsServiceImpl implements ProjectorsService {

    private final ProjectsRepository repository;
    private final UsersRepository usersRepository;
    private final RequestMapper requestMapper;

    @Override
    @Transactional
    public ProjectResponse saveProjets(ProjectRequest projectRequest) {
        String normalizedUsername = projectRequest.username().trim();
        String normalizedProjectName = projectRequest.projectName().trim();

        // 1. Validar se o utilizador existe
        Users users = usersRepository.findByUsername(normalizedUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Utilizador não existe."));

        // 2. Evitar conflito explícito com uk_project_by_user (username, project_name)
        if (repository.existsByUsernameAndProjectName(normalizedUsername, normalizedProjectName)) {
            throw new DataIntegrityViolationException(
                    "Já existe um projeto com o nome '" + normalizedProjectName + "' para o utilizador '" + normalizedUsername + "'."
            );
        }

        // 3. Criar e mapear a entidade (garante users_id via relação Users)
        Projects projects = new Projects();
        projects.setUsername(users.getUsername());
        projects.setProjectName(normalizedProjectName);
        projects.setRequiredHours(projectRequest.requiredHours());
        projects.setHourlyRate(projectRequest.hourlyRate());
        projects.setUsers(users);

        // 4. Salvar na BD
        Projects savedProject = repository.save(projects);

        // 5. Retornar resposta formatada
        return requestMapper.mapToProjectResponse(savedProject);
    }

    @Override
    public List<ProjectResponse> findAllByUsername(String username) {
        List<Projects> projects = repository.findByUsernameOrderByCreatedAtDesc(username);
        return projects.stream()
                .map(requestMapper::mapToProjectResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public ProjectResponse updateProject(String username, String oldProjectName, ProjectRequest request) {
        Projects project = repository.findByUsernameAndProjectName(username, oldProjectName)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado"));

        // Se o nome mudou, removemos o registro com o ID antigo
        if (!oldProjectName.equals(request.projectName())) {
            repository.delete(project);
            // Criamos uma nova instância com os dados do request
            project = requestMapper.mapToProjectEntity(request);
            project.setUsername(username);
        } else {
            requestMapper.updateProjectFromRequest(request, project);
        }

        Projects saved = repository.save(project);
        return requestMapper.mapToProjectResponse(saved);
    }

    @Override
    @Transactional
    public void deleteProject(String username, String projectName) {
        ProjectId id = new ProjectId(username, projectName);
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Projeto não encontrado para exclusão");
        }
        repository.deleteById(id);
    }

    @Override
    public ProjectResponse findByUsernameAndProjectName(String username, String projectName) {
        return repository.findByUsernameAndProjectName(username, projectName)
                // CORREÇÃO: Usar o mapper injetado para converter Projects -> ProjectResponse
                .map(requestMapper::mapToProjectResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto '" + projectName + "' não encontrado para o utilizador " + username));
    }
}