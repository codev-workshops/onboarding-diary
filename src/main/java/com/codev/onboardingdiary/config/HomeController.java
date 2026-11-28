package com.codev.onboardingdiary.config;

import com.codev.onboardingdiary.security.AppUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    @GetMapping("/")
    public String home(@AuthenticationPrincipal AppUserDetails user) {
        if (user == null) {
            return "redirect:/login.html";
        }
        return switch (user.getRole()) {
            case NEW_RECRUIT -> "redirect:/recruit/dashboard.html";
            case MANAGER -> "redirect:/manager/dashboard.html";
            case ADMIN -> "redirect:/admin/dashboard.html";
        };
    }
}
