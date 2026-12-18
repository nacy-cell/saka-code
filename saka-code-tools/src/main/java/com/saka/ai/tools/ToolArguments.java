package com.saka.ai.tools;

import com.saka.ai.types.ToolException;

import java.util.Map;


final class ToolArguments {

    static String requireString(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value == null)
            throw new ToolException("Missing required argument \"" + key + "\"");
        if (!(value instanceof String text))
            throw new ToolException("Argument \"" + key + "\" must be a string");
        if (text.isBlank())
            throw new ToolException("Argument \"" + key + "\" must not be blank");
        return text;
    }

    static String requireStringAllowingEmpty(Map<String, Object> arguments, String key) {
        if (!arguments.containsKey(key) || arguments.get(key) == null)
            throw new ToolException("Missing required argument \"" + key + "\"");
        Object value = arguments.get(key);
        if (!(value instanceof String text))
            throw new ToolException("Argument \"" + key + "\" must be a string");
        return text;
    }

    static int optionalInt(Map<String, Object> arguments, String key, int fallback, int minimum) {
        Object value = arguments.get(key);
        int result;
        switch (value) {
            case null -> result = fallback;
            case Number number -> result = number.intValue();
            case String text -> {
                try {
                    result = Integer.parseInt(text.trim());
                } catch (NumberFormatException e) {
                    throw new ToolException("Argument \"" + key + "\" must be an integer");
                }
            }
            default -> throw new ToolException("Argument \"" + key + "\" must be an integer");
        }

        if (result < minimum)
            throw new ToolException("Argument \"" + key + "\" must be >= " + minimum);

        return result;
    }

    static String optionalString(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value == null)
            return null;
        if (!(value instanceof String text))
            throw new ToolException("Argument \"" + key + "\" must be a string");
        return text.isBlank() ? null : text.trim();
    }

}