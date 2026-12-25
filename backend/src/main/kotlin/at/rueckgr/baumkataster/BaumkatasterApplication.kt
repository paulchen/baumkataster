package at.rueckgr.baumkataster

import at.rueckgr.baumkataster.importer.ImportService
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import kotlin.system.exitProcess

@SpringBootApplication
class BaumkatasterApplication

fun main(args: Array<String>) {
    if (args.isEmpty() || args.first().startsWith("--")) {
        runApplication<BaumkatasterApplication>(*args)
        return
    }
    if (args[0] != "import" || args.size !in 2..3 || args[1].startsWith("-") ||
        (args.size == 3 && args[2] != "--dry-run")
    ) {
        System.err.println("Usage: import WIEN|GRAZ|LINZ|INNSBRUCK|ALL [--dry-run]")
        exitProcess(2)
    }
    runApplication<BaumkatasterApplication>("--import.enabled=false", "--spring.main.web-application-type=none").use { context ->
        context.getBean(ImportService::class.java).run(args[1].uppercase(), dryRun = args.size == 3)
    }
}
