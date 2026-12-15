package com.saka.ai.model;

import com.saka.ai.types.Message;
import com.saka.ai.types.ToolSpec;

import java.util.List;


public interface LlmClient {

    ChatResponse chat(List<Message> messages, List<ToolSpec> tools);

}