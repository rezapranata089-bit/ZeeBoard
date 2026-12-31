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
        val limitedLayouts = get("res").walkTopDown()
            .filter { it.isFile && it.extension == "xml" }
            .filter { it.parentFile?.name?.startsWith("layout") == true }
            .filter { maxLengthAttribute.containsMatchIn(it.readText()) }
            .toList()

        val dictionaryLayouts = limitedLayouts.filter { file ->
            val content = file.readText()
            file.name.contains("dictionary", ignoreCase = true) ||
                content.contains("dictionary", ignoreCase = true) ||
                content.contains("shortcut", ignoreCase = true)
        }

        dictionaryLayouts.forEach { file ->
            file.writeText(file.readText().replace(maxLengthAttribute, ""))
            logger.info("Removed maxLength from ${file.parentFile?.name}/${file.name}")
        }

        if (dictionaryLayouts.isEmpty()) {
            logger.warning(
                "No dictionary layout matched. Layouts with maxLength: " +
                    limitedLayouts.joinToString { "${it.parentFile?.name}/${it.name}" },
            )
        }
    }
}