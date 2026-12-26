package at.rueckgr.baumkataster.importer

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.SchedulingConfigurer
import org.springframework.scheduling.config.CronTask
import org.springframework.scheduling.config.ScheduledTaskRegistrar
import org.springframework.scheduling.support.CronTrigger
import java.time.ZoneId

/** The single coordinator for all enabled municipalities implements this interface. */
fun interface ImportJob {
    fun importAll()
}

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = ["import.enabled"], havingValue = "true")
@EnableScheduling
class ImportScheduling(
    private val job: ImportJob?,
    @Value("\${import.cron:0 9 10 4 * *}") private val cron: String,
    @Value("\${import.timezone:Europe/Vienna}") private val timezone: String,
) : SchedulingConfigurer {
    override fun configureTasks(registrar: ScheduledTaskRegistrar) {
        if (job == null) {
            LoggerFactory.getLogger(javaClass).warn("No ImportJob registered. Skipping scheduled imports.")
            return
        }
        registrar.addCronTask(CronTask(job::importAll, CronTrigger(cron, ZoneId.of(timezone))))
    }
}
