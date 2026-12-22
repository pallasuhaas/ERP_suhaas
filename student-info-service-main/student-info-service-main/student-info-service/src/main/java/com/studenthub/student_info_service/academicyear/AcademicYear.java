package com.studenthub.student_info_service.academicyear;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.*;

import java.time.LocalDate;

/** A school year such as 2026-27 (normally 1 April to 31 March). Exactly one is marked current. */
@Entity
@Table(name = "academic_year")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AcademicYear {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "academic_year_id")
    private Long academicYearId;

    /** e.g. 2026-27 (JSON name yearLabel, as the admin Finance tab sends it) */
    @Column(name = "label", nullable = false, unique = true, length = 7)
    @NotNull
    @Pattern(regexp = "\\d{4}-\\d{2}", message = "must look like 2026-27")
    private String yearLabel;

    @Column(name = "start_date", nullable = false)
    @NotNull
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    @NotNull
    private LocalDate endDate;

    @JsonProperty("isCurrent")
    @Column(name = "is_current", nullable = false)
    private boolean current;
}
