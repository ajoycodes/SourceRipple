package io.sourceripple.service.monitor;

import io.sourceripple.config.SourceRippleProperties;
import io.sourceripple.config.SourceRippleProperties.SchedulerMode;
import io.sourceripple.entity.enums.RunTrigger;
import io.sourceripple.service.assessment.ChangeAssessmentService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class InternalSchedulerLoop {

    private final MonitorService monitors;
    private final ChangeAssessmentService assessments;
    private final SourceRippleProperties.Scheduler scheduler;

    public InternalSchedulerLoop(
            MonitorService monitors, ChangeAssessmentService assessments, SourceRippleProperties properties) {
        this.monitors = monitors;
        this.assessments = assessments;
        this.scheduler = properties.scheduler();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initGauges() {
        monitors.refreshGauges();
    }

    @Scheduled(fixedDelayString = "${sourceripple.scheduler.loop-interval}")
    public void tick() {
        if (scheduler.mode() != SchedulerMode.EXTERNAL) {
            monitors.runDueWork(scheduler.tickBudget(), RunTrigger.SCHEDULED);
            assessments.labelPending();
        }
    }
}
