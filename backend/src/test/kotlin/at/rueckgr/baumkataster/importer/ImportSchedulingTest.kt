package at.rueckgr.baumkataster.importer

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.scheduling.config.CronTask
import org.springframework.scheduling.config.ScheduledTaskHolder
import org.springframework.scheduling.support.SimpleTriggerContext
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ImportSchedulingTest {
    class RecordingJob : ImportJob {
        var calls = 0

        override fun importAll() {
            calls++
        }
    }

    private val runner = ApplicationContextRunner()
        .withUserConfiguration(ImportScheduling::class.java, RecordingJob::class.java)

    @Test
    fun `scheduled imports are disabled by default`() {
        runner.run { context ->
            assertThat(context.getBeansOfType(ScheduledTaskHolder::class.java)).isEmpty()
        }
    }

    @Test
    fun `initial import is absent in CLI mode and can be disabled for the server`() {
        ApplicationContextRunner().withUserConfiguration(InitialImport::class.java).run {
            assertThat(it.getBeansOfType(InitialImport::class.java)).isEmpty()
        }
        WebApplicationContextRunner().withUserConfiguration(InitialImport::class.java)
            .withPropertyValues("import.initial.enabled=false").run {
                assertThat(it.getBeansOfType(InitialImport::class.java)).isEmpty()
            }
    }

    @Test
    fun `no task is registered without an importer`() {
        ApplicationContextRunner()
            .withUserConfiguration(ImportScheduling::class.java)
            .withPropertyValues("import.enabled=true")
            .run { context ->
                assertThat(context.getBean(ScheduledTaskHolder::class.java).scheduledTasks).isEmpty()
            }
    }

    @Test
    fun `run at 10 09 Vienna time on the fourth across both clock changes`() {
        runner.withPropertyValues("import.enabled=true").run { context ->
            val task = context.getBean(ScheduledTaskHolder::class.java).scheduledTasks.single().task as CronTask
            fun next(after: String) = task.trigger.nextExecution(
                SimpleTriggerContext(Clock.fixed(Instant.parse(after), ZoneOffset.UTC)),
            )

            assertThat(next("2026-03-04T09:09:00Z")).isEqualTo(Instant.parse("2026-04-04T08:09:00Z"))
            assertThat(next("2026-10-04T08:09:00Z")).isEqualTo(Instant.parse("2026-11-04T09:09:00Z"))
            task.runnable.run()
            assertThat(context.getBean(RecordingJob::class.java).calls).isEqualTo(1)
        }
    }
}
