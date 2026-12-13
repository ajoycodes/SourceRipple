package io.sourceripple.controller;

import io.sourceripple.config.SourceRippleProperties;
import io.sourceripple.config.SourceRippleProperties.SchedulerMode;
import io.sourceripple.dto.monitor.TickResponse;
import io.sourceripple.entity.enums.RunTrigger;
import io.sourceripple.exception.ConflictException;
import io.sourceripple.exception.ErrorCode;
import io.sourceripple.exception.NotFoundException;
import io.sourceripple.service.assessment.ChangeAssessmentService;
import io.sourceripple.service.monitor.MonitorService;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SchedulerController {

    private final MonitorService monitor;
    private final ChangeAssessmentService assessments;
    private final SourceRippleProperties.Scheduler scheduler;
    private final AtomicBoolean tickRunning = new AtomicBoolean();

    public SchedulerController(
            MonitorService monitor, ChangeAssessmentService assessments, SourceRippleProperties properties) {
        this.monitor = monitor;
        this.assessments = assessments;
        this.scheduler = properties.scheduler();
    }

    @PostMapping("/internal/scheduler/tick")
    public TickResponse tick() {
        if (scheduler.mode() == SchedulerMode.INTERNAL) {
            throw new NotFoundException("The external scheduler is disabled.");
        }
        if (!tickRunning.compareAndSet(false, true)) {
            throw new ConflictException(ErrorCode.TICK_IN_PROGRESS, "A scheduler tick is already running.");
        }

        try {
            var result = monitor.runDueWork(scheduler.tickBudget(), RunTrigger.TICK);
            assessments.labelPending();
            return new TickResponse(result.sourcesProcessed(), result.deliveriesAttempted(), result.remainingDue());
        } finally {
            tickRunning.set(false);
        }
    }
}
