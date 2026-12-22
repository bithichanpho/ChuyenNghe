package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import vn.chuyennghe.common.util.DateUtils;

/**
 * Bài viết thuộc chuyên mục "Chuyện nghề" (cẩm nang / câu chuyện nghề nghiệp).
 */
@Entity
@Table(name = "stories")
@Getter
@Setter
@NoArgsConstructor
public class Story {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Tên file ảnh trong assets/img. */
    @Column(length = 120)
    private String image;

    @Column(length = 150)
    private String kicker;

    @Column(nullable = false, length = 250)
    private String title;

    @Column(length = 500)
    private String excerpt;

    @Column(length = 120)
    private String author;

    @Column(name = "published_at")
    private LocalDate publishedAt;

    private int minutes;

    /** Nội dung bài viết; các đoạn cách nhau bằng dòng trống. */
    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String body;

    @Column(nullable = false)
    private boolean featured = false;

    public List<String> getBodyParagraphs() {
        if (body == null || body.isBlank()) {
            return List.of();
        }
        return Arrays.stream(body.split("\n\\s*\n")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public String getDateText() {
        return DateUtils.formatDate(publishedAt);
    }
}
