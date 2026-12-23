package com.saka.ai.agent;


import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseStateMachineTest {

    @Test
    void startsInPlanning() {
        PhaseStateMachine phases = new PhaseStateMachine();

        assertEquals(AgentPhase.PLANNING, phases.current());
        assertEquals("[规划]", AgentPhase.PLANNING.prefix());
        assertEquals("[执行]", AgentPhase.EXECUTING.prefix());
        assertEquals("[验证]", AgentPhase.VERIFYING.prefix());
    }

    @Test
    void recognizesExecutionConfirmations() {
        assertTrue(PhaseStateMachine.isExecutionConfirmation("执行"));
        assertTrue(PhaseStateMachine.isExecutionConfirmation(" 执行。 "));
        assertTrue(PhaseStateMachine.isExecutionConfirmation("确认计划"));
        assertTrue(PhaseStateMachine.isExecutionConfirmation("YES"));
        assertFalse(PhaseStateMachine.isExecutionConfirmation("执行任务：创建 Hello"));
        assertFalse(PhaseStateMachine.isExecutionConfirmation("请检查代码"));
        assertFalse(PhaseStateMachine.isExecutionConfirmation(null));
    }

    @Test
    void switchesToExecutingOnUserConfirmation() {
        PhaseStateMachine phases = new PhaseStateMachine();

        assertEquals(Optional.empty(), phases.onUserInput("先看看代码"));
        assertEquals(AgentPhase.PLANNING, phases.current());

        Optional<PhaseStateMachine.Transition> transition = phases.onUserInput("执行");
        assertTrue(transition.isPresent());
        assertEquals(AgentPhase.PLANNING, transition.get().from());
        assertEquals(AgentPhase.EXECUTING, transition.get().to());
        assertEquals(AgentPhase.EXECUTING, phases.current());

        assertEquals(Optional.empty(), phases.onUserInput("执行"));
    }

    @Test
    void limitsToolsByPhase() {
        PhaseStateMachine phases = new PhaseStateMachine();
        assertTrue(phases.allows("read_file"));
        assertTrue(phases.allows("grep"));
        assertTrue(phases.allows("list_files"));
        assertTrue(phases.allows("report_spec_mismatch"));
        assertFalse(phases.allows("write_file"));
        assertFalse(phases.allows("run_shell"));
        assertFalse(phases.allows("run_test"));
        assertTrue(phases.rejectionMessage("write_file").contains("[规划]"));

        phases.transitionTo(AgentPhase.EXECUTING);
        assertTrue(phases.allows("write_file"));
        assertTrue(phases.allows("run_shell"));
        assertTrue(phases.allows("run_test"));

        phases.transitionTo(AgentPhase.VERIFYING);
        assertTrue(phases.allows("read_file"));
        assertTrue(phases.allows("run_test"));
        assertTrue(phases.allows("report_spec_mismatch"));
        assertFalse(phases.allows("write_file"));
        assertFalse(phases.allows("run_shell"));
        assertTrue(phases.rejectionMessage("write_file").contains("[验证]"));
    }

    @Test
    void testResultsDriveVerificationTransitions() {
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        Optional<PhaseStateMachine.Transition> passed = phases.onTestResult(true);
        assertTrue(passed.isPresent());
        assertEquals(AgentPhase.VERIFYING, passed.get().to());
        assertEquals(AgentPhase.VERIFYING, phases.current());

        Optional<PhaseStateMachine.Transition> failed = phases.onTestResult(false);
        assertTrue(failed.isPresent());
        assertEquals(AgentPhase.EXECUTING, failed.get().to());
        assertEquals(AgentPhase.EXECUTING, phases.current());

        assertEquals(Optional.empty(), phases.onTestResult(false));
    }
}