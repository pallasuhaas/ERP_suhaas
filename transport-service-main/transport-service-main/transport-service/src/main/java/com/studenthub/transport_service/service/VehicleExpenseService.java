package com.studenthub.transport_service.service;

import com.studenthub.transport_service.data.model.ExpenseCategory;
import com.studenthub.transport_service.data.model.VehicleExpense;
import com.studenthub.transport_service.data.repository.VehicleExpenseRepository;
import com.studenthub.transport_service.data.repository.VehicleRepository;
import com.studenthub.transport_service.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class VehicleExpenseService {

    private final VehicleExpenseRepository repository;
    private final VehicleRepository vehicleRepository;

    public VehicleExpenseService(VehicleExpenseRepository repository, VehicleRepository vehicleRepository) {
        this.repository = repository;
        this.vehicleRepository = vehicleRepository;
    }

    public List<VehicleExpense> getAll(Long vehicleId) {
        return vehicleId == null ? repository.findAllByOrderByExpenseDateDescExpenseIdDesc()
                : repository.findByVehicleVehicleIdOrderByExpenseDateDesc(vehicleId);
    }

    public VehicleExpense getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found with id: " + id));
    }

    public VehicleExpense create(Long vehicleId, VehicleExpense expense) {
        expense.setVehicle(vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found with id: " + vehicleId)));
        validate(expense);
        return repository.save(expense);
    }

    public VehicleExpense update(Long id, VehicleExpense updated) {
        VehicleExpense existing = getById(id);
        existing.setExpenseDate(updated.getExpenseDate());
        existing.setCategory(updated.getCategory());
        existing.setAmount(updated.getAmount());
        existing.setLitres(updated.getLitres());
        existing.setOdometerKm(updated.getOdometerKm());
        existing.setVendor(updated.getVendor());
        existing.setNotes(updated.getNotes());
        validate(existing);
        return repository.save(existing);
    }

    public void delete(Long id) {
        repository.delete(getById(id));
    }

    // litres only make sense for fuel
    private void validate(VehicleExpense e) {
        if (e.getLitres() != null && e.getCategory() != ExpenseCategory.FUEL) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "litres can only be given for FUEL expenses.");
        }
    }
}
