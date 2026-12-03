package com.onboardingdiary.controller;

import com.onboardingdiary.dto.ReferenceItemResponse;
import com.onboardingdiary.service.ReferenceDataService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReferenceDataController {

    private final ReferenceDataService referenceDataService;

    @GetMapping("/departments")
    public List<ReferenceItemResponse> getDepartments() {
        return referenceDataService.getDepartments();
    }

    @GetMapping("/task-categories")
    public List<ReferenceItemResponse> getTaskCategories() {
        return referenceDataService.getTaskCategories();
    }
}
