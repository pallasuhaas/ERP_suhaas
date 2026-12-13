package com.studenthub.student_info_service.data.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;

/** How many students a class (grade + section) can take. Used for fill-rate in enrollment analytics. */
@Entity
@Table(name = "class_capacity",
       uniqueConstraints = @UniqueConstraint(name = "uk_class_capacity_grade_section", columnNames = {"grade_level", "section"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClassCapacity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "class_capacity_id")
    private Long classCapacityId;

    @Column(name = "grade_level", nullable = false, length = 50)
    @NotBlank
    @Pattern(regexp = "\\s*\\d{1,2}\\s*", message = "must be a grade number (e.g. 8)")
    private String gradeLevel;

    @Column(name = "section", nullable = false, length = 50)
    @NotBlank
    @Size(max = 50)
    private String section;

    @Column(name = "capacity", nullable = false)
    @NotNull
    @Min(value = 1, message = "must be at least 1")
    @Max(value = 200, message = "must be at most 200")
    private Integer capacity;
}
