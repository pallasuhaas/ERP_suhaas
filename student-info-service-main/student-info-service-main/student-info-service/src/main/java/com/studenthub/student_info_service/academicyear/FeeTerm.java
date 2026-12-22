package com.studenthub.student_info_service.academicyear;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;

/** A fee term inside an academic year (e.g. April-July) with the share of the year's fees due in it. */
@Entity
@Table(name = "fee_term", indexes = @Index(name = "idx_fee_term_year", columnList = "academic_year_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FeeTerm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "term_id")
    private Long termId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_year_id", nullable = false)
    private AcademicYear academicYear;

    @Column(name = "term_name", nullable = false, length = 60)
    @NotBlank
    @Size(max = 60)
    private String termName;

    @Column(name = "start_date", nullable = false)
    @NotNull
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    @NotNull
    private LocalDate endDate;

    /** share of the year's fees due in this term (optional) */
    @Column(name = "fee_percentage")
    @DecimalMin(value = "0", message = "must be between 0 and 100")
    @DecimalMax(value = "100", message = "must be between 0 and 100")
    private Double feePercentage;

    /** for clients: which year this term belongs to */
    public Long getAcademicYearId() {
        return academicYear == null ? null : academicYear.getAcademicYearId();
    }
}
