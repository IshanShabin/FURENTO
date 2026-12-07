package com.furniture.rental.controller;

import com.furniture.rental.entity.User;
import com.furniture.rental.security.LoginRateLimitFilter;
import com.furniture.rental.service.UserService;
import com.furniture.rental.service.EmailNotificationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {

    @Autowired
    private UserService userService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @InitBinder("user")
    public void restrictBinding(WebDataBinder binder) {
        binder.setAllowedFields("firstName", "lastName", "email", "username", "password");
    }

    @GetMapping("/login")
    public String login(@RequestParam(required = false) String error,
            @RequestParam(required = false) String locked,
            @RequestParam(required = false) String logout, Model model) {
        if (locked != null) {
            model.addAttribute("loginError", LoginRateLimitFilter.LOCKED_MESSAGE);
        } else if (error != null) {
            model.addAttribute("loginError", "Invalid username or password.");
        }
        if (logout != null) {
            model.addAttribute("logoutMessage", "You have been logged out successfully.");
        }
        return "login";
    }

    @GetMapping("/register")
    public String register(Model model) {
        model.addAttribute("user", new User());
        return "register";
    }

    @PostMapping("/register")
    public String registerUser(@ModelAttribute("user") User user, Model model,
            RedirectAttributes redirectAttributes) {

        try {
            userService.registerUser(user);
        } catch (IllegalArgumentException exception) {
            model.addAttribute("registerError", exception.getMessage());
            return "register";
        } catch (DataIntegrityViolationException exception) {
            model.addAttribute("registerError", "That username is already taken.");
            return "register";
        }

        // Send welcome email after successful registration
        eventPublisher.publishEvent(new EmailNotificationEvent(
                user.getEmail(),
                user.getFirstName(),
                "Welcome to FURENTO!",
                "Welcome to FURENTO!",
                "Your account has been created successfully. "
                        + "Explore our furniture collection and enjoy "
                        + "a convenient rental experience.",
                null));

        redirectAttributes.addFlashAttribute("registered", true);
        return "redirect:/login";
    }

    @GetMapping("/default")
    public String defaultAfterLogin(org.springframework.security.core.Authentication auth) {
        if (auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))) {
            return "redirect:/admin/dashboard";
        }
        return "redirect:/";
    }
}