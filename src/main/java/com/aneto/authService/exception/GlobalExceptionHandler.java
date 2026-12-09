package com.aneto.authService.exception;

import com.aneto.authService.dto.response.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import jakarta.servlet.http.HttpServletRequest;

import java.net.ConnectException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException e) {
        if (e instanceof org.springframework.web.ErrorResponse springError) {
            log.warn("Erro HTTP {}: {}", springError.getStatusCode().value(), sanitizeLog(e.getMessage()));
            return build(springError.getStatusCode(), "Pedido inválido.");
        }
        log.error("Erro de runtime: {}", sanitizeLog(e.getMessage()), e);
        return build(HttpStatus.BAD_REQUEST, "Pedido inválido.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException e) {
        log.warn("Argumento inválido: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.BAD_REQUEST, "Parâmetro ou argumento inválido.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            String safeField = sanitizeToken(fieldError.getField());
            errors.put(safeField, "Valor inválido para o campo.");
        }
        log.warn("Erro de validação em {} campo(s)", errors.size());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body(errors);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(BadCredentialsException e) {
        log.warn("Falha de BadCredentials: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.UNAUTHORIZED, "Credenciais inválidas.");
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ErrorResponse> handleDisabled(DisabledException e) {
        log.warn("Tentativa de login com conta não ativada: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.FORBIDDEN, "Esta conta ainda não foi ativada. Verifique o seu e-mail.");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e) {
        log.warn("Falha de autenticação: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.UNAUTHORIZED, "Falha de autenticação.");
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ErrorResponse> handleResourceAccess(ResourceAccessException e) {
        log.warn("Falha ao aceder a serviço externo: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.SERVICE_UNAVAILABLE, "Serviço externo indisponível. Tente novamente mais tarde.");
    }

    @ExceptionHandler(ConnectException.class)
    public ResponseEntity<ErrorResponse> handleConnectException(ConnectException e) {
        log.warn("Falha de conexão: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.SERVICE_UNAVAILABLE, "Serviço remoto indisponível. Tente novamente mais tarde.");
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e) {
        log.warn("Utilizador não encontrado: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.NOT_FOUND, "Utilizador não encontrado.");
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidToken(InvalidTokenException e) {
        log.warn("Token inválido ou expirado: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.UNAUTHORIZED, "Token inválido ou expirado.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException e) {
        e.getMostSpecificCause();
        String rootMessage = e.getMostSpecificCause().getMessage();
        log.warn("Violação de integridade de dados: {}", sanitizeLog(rootMessage));

        String lower = rootMessage.toLowerCase();
        if (lower.contains("uk_project_by_user") || lower.contains("duplicate key") || lower.contains("23505")) {
            return build(HttpStatus.CONFLICT, "Já existe um registo com estes dados.");
        }
        if (lower.contains("not-null") || lower.contains("23502")) {
            return build(HttpStatus.BAD_REQUEST, "Existem campos obrigatórios em falta ou inválidos.");
        }
        if (lower.contains("foreign key") || lower.contains("23503")) {
            return build(HttpStatus.BAD_REQUEST, "Referência inválida a utilizador ou recurso relacionado.");
        }

        return build(HttpStatus.CONFLICT, "Os dados já existem ou violam uma restrição.");
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ErrorResponse> handleSecurityException(SecurityException e) {
        log.warn("Violação de segurança: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.FORBIDDEN, "Operação não permitida.");
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException e) {
        log.warn("Recurso não encontrado: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.NOT_FOUND, "Recurso não encontrado.");
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException e) {
        log.warn("Conflito: {}", sanitizeLog(e.getMessage()));
        return build(HttpStatus.CONFLICT, "Conflito com o estado atual do recurso.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        String safeParam = sanitizeToken(ex.getParameterName());
        log.warn("Parâmetro em falta: {}", safeParam);
        return build(HttpStatus.BAD_REQUEST, "Parâmetro obrigatório em falta: " + safeParam);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse springError) {
            log.warn("Erro HTTP GenericException {}: {}", springError.getStatusCode().value(), sanitizeLog(e.getMessage()));
            return build(springError.getStatusCode(), "Erro ao processar o pedido.");
        }
        log.error("Erro inesperado: {}", sanitizeLog(e.getMessage()), e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno do servidor.");
    }
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        String safeUri = sanitizePath(request.getRequestURI());
        String safeQuery = sanitizeLog(request.getQueryString());
        log.warn("Access denied for authenticated request | method={} uri={} query={} detail={}",
                request.getMethod(), safeUri, safeQuery, sanitizeLog(ex.getMessage()));
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "Access Denied");
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }
    private ResponseEntity<ErrorResponse> build(HttpStatusCode status, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(message, status.value()));
    }

    private String sanitizeLog(String input) {
        if (input == null) {
            return "";
        }
        return input.replaceAll("[\\r\\n\\t]", "_");
    }

    private String sanitizeToken(String value) {
        if (value == null) {
            return "unknown";
        }
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String sanitizePath(String uri) {
        if (uri == null) {
            return "";
        }
        return uri.replaceAll("[^a-zA-Z0-9/_-]", "_");
    }
}