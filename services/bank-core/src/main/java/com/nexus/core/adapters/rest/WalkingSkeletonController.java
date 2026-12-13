package com.nexus.core.adapters.rest;

import com.nexus.core.common.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/core")
public class WalkingSkeletonController {

    @GetMapping("/ping")
    public Map<String, Object> ping(HttpServletRequest request) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("service", "bank-core-service");
        response.put("status", "UP");
        response.put("virtual_thread", Thread.currentThread().isVirtual());
        response.put("request_id", attrOrEmpty(request, RequestContext.ATTR_REQUEST_ID));
        response.put("user_id", attrOrEmpty(request, RequestContext.ATTR_USER_ID));
        return response;
    }

    private String attrOrEmpty(HttpServletRequest request, String name) {
        Object val = request.getAttribute(name);
        return val != null ? val.toString() : "";
    }
}
