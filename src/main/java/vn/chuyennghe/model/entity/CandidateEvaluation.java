package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
@Table(name = "candidate_evaluations",
        uniqueConstraints = @UniqueConstraint(name = "uk_candidate_evaluation_interview_evaluator",
                columnNames = {"interview_id", "evaluator_id"}),
        indexes = {
                @Index(name = "idx_evaluation_application", columnList = "application_id"),
                @Index(name = "idx_evaluation_interview", columnList = "interview_id"),
                @Index(name = "idx_evaluation_evaluator", columnList = "evaluator_id")
        })
@Getter @Setter @NoArgsConstructor
public class CandidateEvaluation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "evaluator_id", nullable = false)
    private User evaluator;

    /** Scorecard thuộc đúng một Interview Round; nullable cho dữ liệu cũ chưa gắn vòng. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interview_id")
    private Interview interview;

    @Column(name = "skill_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal skillScore;
    @Column(name = "experience_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal experienceScore;
    @Column(name = "technical_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal technicalScore;
    @Column(name = "interview_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal interviewScore;
    @Column(name = "culture_fit_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal cultureFitScore;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "recommendation", length = 20)
    private EvaluationRecommendation recommendation;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String comments;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    @Transient
    public BigDecimal getOverallScoreDecimal() {
        BigDecimal sum = skillScore.add(experienceScore)
                .add(technicalScore)
                .add(interviewScore)
                .add(cultureFitScore);
        return sum.divide(BigDecimal.valueOf(5), 2, RoundingMode.HALF_UP);
    }

    @Transient
    public double getOverallScore() {
        return getOverallScoreDecimal().doubleValue();
    }
}
