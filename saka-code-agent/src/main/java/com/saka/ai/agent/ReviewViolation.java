package com.saka.ai.agent;

public record ReviewViolation(String location, String reason) {

    public ReviewViolation {
        location = location == null || location.isBlank() ? "?" : location.trim();
        reason = reason == null || reason.isBlank() ? "未说明原因" : reason.trim();
    }

    public String display() {
        return "✗ 越界：" + location + " — " + reason;
    }
}
