package com.hackcamp.data_quality_sentinel.controller; // MVC web controller for auth pages

import com.hackcamp.data_quality_sentinel.service.AuthService; // Handles user registration logic
import org.springframework.stereotype.Controller; // Marks class as an MVC view controller
import org.springframework.ui.Model; // Passes attributes to Thymeleaf templates
import org.springframework.web.bind.annotation.GetMapping; // Handles HTTP GET requests
import org.springframework.web.bind.annotation.PostMapping; // Handles HTTP POST requests
import org.springframework.web.bind.annotation.RequestParam; // Binds form query/body parameters
import org.springframework.web.servlet.mvc.support.RedirectAttributes; // Passes flash messages across redirects

@Controller
public class AuthController {

    private final AuthService authService; // Service dependency

    public AuthController(AuthService authService) {
        this.authService = authService; // Inject AuthService
    }

    @GetMapping("/login")
    public String showLoginPage(@RequestParam(value = "error", required = false) String error,
                                @RequestParam(value = "locked", required = false) String locked,
                                @RequestParam(value = "logout", required = false) String logout,
                                Model model) {
        // Add clear user-facing feedback based on redirect query parameter
        if (locked != null) {
            model.addAttribute("errorMessage", "Account temporarily locked for 5 minutes after 5 failed login attempts.");
        } else if (error != null) {
            model.addAttribute("errorMessage", "Invalid email or password.");
        }
        if (logout != null) {
            model.addAttribute("infoMessage", "You have been logged out.");
        }
        return "login"; // Renders src/main/resources/templates/login.html
    }

    @GetMapping("/register")
    public String showRegisterPage() {
        return "register"; // Renders src/main/resources/templates/register.html
    }

    @PostMapping("/register")
    public String handleRegister(@RequestParam("email") String email,
                                 @RequestParam("password") String password,
                                 Model model,
                                 RedirectAttributes redirectAttributes) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(); // Normalize email format

        // Validate email syntax
        if (!normalizedEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            model.addAttribute("errorMessage", "Please enter a valid email address.");
            model.addAttribute("email", normalizedEmail);
            return "register";
        }

        // Enforce minimum password length
        if (password == null || password.length() < 8) {
            model.addAttribute("errorMessage", "Password must be at least 8 characters long.");
            model.addAttribute("email", normalizedEmail);
            return "register";
        }

        boolean created = authService.registerUser(normalizedEmail, password); // Hash and save new user
        if (!created) {
            model.addAttribute("errorMessage", "An account with that email already exists.");
            model.addAttribute("email", normalizedEmail);
            return "register";
        }

        redirectAttributes.addFlashAttribute("infoMessage", "Registration successful. Please log in."); // Flash message after redirect
        return "redirect:/login"; // Send user to login screen
    }
}