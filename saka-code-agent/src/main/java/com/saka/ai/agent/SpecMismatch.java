package com.saka.ai.agent;

import java.util.Objects;

public record SpecMismatch(String spec, String actual, String location) {

    public SpecMismatch {
        spec = Objects.requireNonNullElse(spec, "");
        actual = Objects.requireNonNullElse(actual, "");
        location = Objects.requireNonNullElse(location, "");
    }
}