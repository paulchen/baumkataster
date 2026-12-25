package at.rueckgr.baumkataster

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class BaumkatasterApplication

fun main(args: Array<String>) {
    runApplication<BaumkatasterApplication>(*args)
}
