package at.rueckgr.baumkataster.importer

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Component

@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = ["import.initial.enabled"], havingValue = "true", matchIfMissing = true)
class InitialImport(
    private val service: ImportService,
    @Qualifier("applicationTaskExecutor") private val executor: TaskExecutor,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        executor.execute {
            try {
                service.importMissing()
            } catch (e: Exception) {
                log.error("Initial import incomplete. Missing sources will be retried on the next startup.", e)
            }
        }
    }
}
