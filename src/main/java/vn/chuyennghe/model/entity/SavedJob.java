package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Việc làm ứng viên đã lưu để xem lại sau.
 */
@Entity
@Table(name = "saved_jobs", uniqueConstraints = @UniqueConstraint(
        name = "uk_saved_jobs_user_job", columnNames = {"user_id", "job_id"}))
@Getter
@Setter
@NoArgsConstructor
public class SavedJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt = LocalDateTime.now();

    @Transient private boolean jobPubliclyAvailable;
    @Transient private String jobAvailabilityLabel;

    public SavedJob(User user, Job job) {
        this.user = user;
        this.job = job;
    }
}
