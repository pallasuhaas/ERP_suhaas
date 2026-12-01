package com.studenthub.transport_service.data.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;
import java.time.LocalDate;

/** Running cost of a vehicle: fuel fills (with litres / odometer), maintenance, repairs, tyres, insurance. */
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Entity
@Table(name = "vehicle_expense")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VehicleExpense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "expense_id")
    private Long expenseId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @Column(name = "expense_date", nullable = false)
    @NotNull
    @PastOrPresent(message = "cannot be in the future")
    private LocalDate expenseDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 20)
    @NotNull
    private ExpenseCategory category;

    @Column(name = "amount", nullable = false)
    @NotNull
    @Positive
    private Double amount;

    @Column(name = "litres")
    @Positive
    private Double litres;

    @Column(name = "odometer_km")
    @PositiveOrZero
    private Integer odometerKm;

    @Column(name = "vendor", length = 150)
    @Size(max = 150)
    private String vendor;

    @Column(name = "notes", length = 500)
    @Size(max = 500)
    private String notes;
}
