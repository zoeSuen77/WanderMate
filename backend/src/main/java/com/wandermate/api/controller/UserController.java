package com.wandermate.api.controller;
import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.service.TripService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController @RequestMapping("/api/v1/users")
public class UserController {
    @GetMapping("/me") public ApiEnvelope<Map<String, Object>> me() {
        return ApiEnvelope.of(Map.of("id", TripService.LOCAL_USER_ID, "email", "local@wandermate.app", "displayName", "旅行家", "mode", "LOCAL"));
    }
}
