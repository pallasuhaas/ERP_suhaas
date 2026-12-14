package com.studenthub.student_info_service.service;

import com.studenthub.student_info_service.data.model.ClassCapacity;
import com.studenthub.student_info_service.data.repository.ClassCapacityRepository;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;

@Service
public class ClassCapacityService {

    private final ClassCapacityRepository repository;

    public ClassCapacityService(ClassCapacityRepository repository) {
        this.repository = repository;
    }

    public List<ClassCapacity> getAll() {
        return repository.findAll().stream()
                .sorted(Comparator.comparing((ClassCapacity c) -> gradeKey(c.getGradeLevel())).thenComparing(ClassCapacity::getSection))
                .toList();
    }

    public ClassCapacity getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Class capacity not found with id: " + id));
    }

    public ClassCapacity create(ClassCapacity c) {
        normalise(c);
        ensureFree(c, null);
        return repository.save(c);
    }

    public ClassCapacity update(Long id, ClassCapacity updated) {
        ClassCapacity existing = getById(id);
        normalise(updated);
        ensureFree(updated, id);
        existing.setGradeLevel(updated.getGradeLevel());
        existing.setSection(updated.getSection());
        existing.setCapacity(updated.getCapacity());
        return repository.save(existing);
    }

    public void delete(Long id) {
        repository.delete(getById(id));
    }

    /** "08 " -> "8", " a" -> "A", so the same class can't be entered twice in different spellings */
    private static void normalise(ClassCapacity c) {
        c.setGradeLevel(String.valueOf(Integer.parseInt(c.getGradeLevel().trim())));
        c.setSection(c.getSection().trim().toUpperCase());
    }

    private void ensureFree(ClassCapacity c, Long ownId) {
        repository.findByGradeLevelAndSection(c.getGradeLevel(), c.getSection())
                .filter(other -> !other.getClassCapacityId().equals(ownId))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Capacity for Grade " + c.getGradeLevel() + "-" + c.getSection() + " is already set. Edit that entry instead.");
                });
    }

    static int gradeKey(String g) {
        try { return Integer.parseInt(g.trim()); } catch (Exception e) { return Integer.MAX_VALUE; }
    }
}
