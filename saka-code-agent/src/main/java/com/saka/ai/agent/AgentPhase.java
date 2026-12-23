package com.saka.ai.agent;

public enum AgentPhase {

    PLANNING("规划"),
    EXECUTING("执行"),
    VERIFYING("验证");

    private final String label;

    AgentPhase(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String prefix() {
        return "[" + label + "]";
    }
}