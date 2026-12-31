package com.akshaykadam.pixelboard.patches.gboard.features.dictionary

import com.akshaykadam.pixelboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import com.akshaykadam.pixelboard.patches.shared.resourcePatch
import java.util.logging.Logger

private val maxLengthAttribute = Regex("""\s+android:maxLength="[^"]*"""")

internal val gboardPersonalDictionaryLimitPatch = resourcePatch(
    description = "Remove the text length limit of personal dictionary entries.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    execute {
        val logger = Logger.getLogger("PersonalDictionaryLimit")
        // Resource names are obfuscated, so match the add-word dialog by its structure:
        // two length-limited fields chained with actionNext and actionDone.
        val dictionaryLayouts = get("res").walkTopDown()
            .filter { it.isFile && it.extension == "xml" }
            .filter { it.parentFile?.name?.startsWith("layout") == true }
            .filter { file ->
                val content = file.readText()
                maxLengthAttribute.findAll(content).count() == 2 &&
                    content.contains("actionNext") &&
                    content.contains("actionDone")
            }
            .toList()

        check(dictionaryLayouts.isNotEmpty()) {
            "Personal dictionary add-word layout not found"
        }

        dictionaryLayouts.forEach { file ->
            file.writeText(file.readText().replace(maxLengthAttribute, ""))
            logger.info("Removed maxLength from ${file.parentFile?.name}/${file.name}")
        }
    }
}
