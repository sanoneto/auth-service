package com.aneto.authService.models;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(ProjectId.class)
@EntityListeners(AuditingEntityListener.class)
@Table(name = "tb_projetos", schema = "auth")
public class Projects {

    @Id
    @NotBlank(message = "Username não pode ser vazio")
    @Column(name = "username", nullable = false)
    private String username;

    @Id
    @NotBlank(message = "Nome do projeto não pode ser vazio")
    @Column(name = "project_name", nullable = false)
    private String projectName;

    @Column(name = "required_hours", nullable = false)
    private Double requiredHours;

    @Column(name = "hourly_rate", nullable = false, columnDefinition = "float8 default 1.1")
    private Double hourlyRate = 1.1;

    @Column(name = "total_value")
    private Double totalValue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "users_id", referencedColumnName = "id", nullable = false)
    @JsonBackReference
    @ToString.Exclude
    private Users users;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    public void calculateTotalValue() {
        if (this.requiredHours != null && this.hourlyRate != null) {
            this.totalValue = this.requiredHours * this.hourlyRate;
        } else {
            this.totalValue = 0.0;
        }
    }
}