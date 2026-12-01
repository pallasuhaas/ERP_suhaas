package com.studenthub.transport_service.data.repository;

import com.studenthub.transport_service.data.model.VehicleExpense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VehicleExpenseRepository extends JpaRepository<VehicleExpense, Long> {
    List<VehicleExpense> findAllByOrderByExpenseDateDescExpenseIdDesc();
    List<VehicleExpense> findByVehicleVehicleIdOrderByExpenseDateDesc(Long vehicleId);
    long countByVehicleVehicleId(Long vehicleId);
}
