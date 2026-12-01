package com.studenthub.transport_service.controller;

import jakarta.validation.Valid;
import com.studenthub.transport_service.data.model.VehicleExpense;
import com.studenthub.transport_service.service.VehicleExpenseService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/vehicle-expenses")
public class VehicleExpenseController {

    private final VehicleExpenseService service;

    public VehicleExpenseController(VehicleExpenseService service) {
        this.service = service;
    }

    @GetMapping
    public List<VehicleExpense> getAll(@RequestParam(required = false) Long vehicleId) {
        return service.getAll(vehicleId);
    }

    @GetMapping("/{id}")
    public VehicleExpense getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @PostMapping
    public VehicleExpense create(@RequestParam Long vehicleId, @Valid @RequestBody VehicleExpense expense) {
        return service.create(vehicleId, expense);
    }

    @PutMapping("/{id}")
    public VehicleExpense update(@PathVariable Long id, @Valid @RequestBody VehicleExpense expense) {
        return service.update(id, expense);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
