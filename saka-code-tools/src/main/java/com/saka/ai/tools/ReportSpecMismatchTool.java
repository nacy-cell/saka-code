package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class ReportSpecMismatchTool implements Tool {

    public static final String NAME = "report_spec_mismatch";
    private static final Pattern LOCATION = Pattern.compile(".+:\\d+(?:-\\d+)?");
    private static final String USAGE = "Arguments: spec (the Spec statement), actual (what the "
            + "code actually does), location (file:line, e.g. \"src/main/java/Foo.java:42\").";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return "Report a mismatch between the task Spec (specs/current.md) and the actual code. "
                + "Call this whenever code and Spec disagree; do not update the Spec or decide by "
                + "yourself which side is authoritative. The runtime pauses and asks the user "
                + "whether to update the Spec. " + USAGE;
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "spec", Map.of("type", "string",
                                "description", "Spec statement (Spec 描述)"),
                        "actual", Map.of("type", "string",
                                "description", "Actual finding in the code (实际发现)"),
                        "location", Map.of("type", "string",
                                "description", "Location as file:line, e.g. src/main/java/Foo.java:42")
                ),
                "required", List.of("spec", "actual", "location")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String spec = ToolArguments.requireString(arguments, "spec").trim();
        String actual = ToolArguments.requireString(arguments, "actual").trim();
        String location = ToolArguments.requireString(arguments, "location").trim();
        if (!LOCATION.matcher(location).matches())
            throw new ToolException("Argument \"location\" must be file:line (e.g. "
                    + "src/main/java/Foo.java:42)");

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("spec_mismatch", true);
        metadata.put("spec", spec);
        metadata.put("actual", actual);
        metadata.put("location", location);

        String content = "Spec mismatch reported; awaiting user confirmation whether to update the Spec.\n"
                + "Spec: " + spec + "\n"
                + "Actual: " + actual + " (" + location + ")\n"
                + "Do not modify specs/current.md until the user confirms.";
        return ToolResult.ok(content, metadata);
    }
}