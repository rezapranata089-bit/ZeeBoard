package com.akshaykadam.pixelboard.patches.gboard.features.clipboard

import com.akshaykadam.pixelboard.patches.gboard.shared.GboardMethodTarget
import com.akshaykadam.pixelboard.patches.gboard.shared.findMutableMethodOrNull
import com.akshaykadam.pixelboard.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import com.akshaykadam.pixelboard.patches.gboard.shared.invokeRegisters
import com.akshaykadam.pixelboard.patches.gboard.shared.isInvoke
import com.akshaykadam.pixelboard.patches.gboard.shared.isOpcode
import com.akshaykadam.pixelboard.patches.gboard.shared.isRegisterOperation
import com.akshaykadam.pixelboard.patches.shared.BytecodePatchContext
import com.akshaykadam.pixelboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import com.akshaykadam.pixelboard.patches.shared.Constants.GBOARD_18610_RELEASE
import com.akshaykadam.pixelboard.patches.shared.Constants.GBOARD_1883_RELEASE
import com.akshaykadam.pixelboard.patches.shared.Constants.GBOARD_1884_RELEASE
import com.akshaykadam.pixelboard.patches.shared.addInstruction
import com.akshaykadam.pixelboard.patches.shared.addInstructions
import com.akshaykadam.pixelboard.patches.shared.bytecodePatch
import com.akshaykadam.pixelboard.patches.shared.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import java.util.logging.Logger

// Batas atas praktis: satu transaksi Binder Android sekitar 1 MB, dipakai bersama.
// Teks non-ASCII memakan lebih banyak byte, dan sebagian aplikasi bisa gagal paste, jadi tes setelah build.
private const val CLIPBOARD_TEXT_LIMIT = 1_000_000
private const val CLIPBOARD_CARD_PREVIEW_LIMIT = 1_024

private val clipboardItemBuilderParameters = listOf(
    "Landroid/content/Context;",
    "Landroid/content/ClipData;",
    "Landroid/content/ClipDescription;",
    "Z",
)
private val clipboardItemBuilder = GboardMethodTarget("Lfok;", "b", clipboardItemBuilderParameters, "Lfmy;")
private val clipboardItemBuilder18610 = GboardMethodTarget("Ljbn;", "b", clipboardItemBuilderParameters, "Ljab;")
private val clipboardCardBinder = GboardMethodTarget("Lfob;", "p", listOf("Lks;", "I"), "V")
private val clipboardCardBinder18610 = GboardMethodTarget("Ljbe;", "p", listOf("Lks;", "I"), "V")

internal val gboardClipboardTextLimitPatch = bytecodePatch(
    description = "Keep up to 1,000,000 characters in each clipboard text entry.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

    execute {
        redirectLargeCommits()
        val (builder, binder) = when (packageMetadata.versionName) {
            GBOARD_1884_RELEASE -> GboardMethodTarget("Lfsn;", "b", clipboardItemBuilderParameters, "Lfrb;") to
                GboardMethodTarget("Lfse;", "p", listOf("Lku;", "I"), "V")
            GBOARD_1883_RELEASE -> GboardMethodTarget("Lfsl;", "b", clipboardItemBuilderParameters, "Lfqz;") to
                GboardMethodTarget("Lfsc;", "p", listOf("Lku;", "I"), "V")
            GBOARD_18610_RELEASE -> clipboardItemBuilder18610 to clipboardCardBinder18610
            else -> clipboardItemBuilder to clipboardCardBinder
        }
        // A miss leaves Gboard's stock text limit in place, so report it in the patch log.
        val logger = Logger.getLogger("ClipboardTextLimit")
        val version = packageMetadata.versionName
        val method = findMutableMethodOrNull(builder)
        val instructions = method?.implementation?.instructions
        if (method == null || instructions == null) {
            logger.warning("Clipboard item builder not found for $version, text limit NOT applied")
            return@execute
        }

        var limitRegister = -1
        val compareIndex = (2 until instructions.lastIndex).firstOrNull { index ->
            val source = instructions[index - 2]
                .invokeRegisters("Ljava/lang/CharSequence;->length()I")
                ?.singleOrNull() ?: return@firstOrNull false
            val moveResult = instructions[index - 1]
            if (!moveResult.isOpcode("MOVE_RESULT")) return@firstOrNull false
            val length = (moveResult as OneRegisterInstruction).registerA
            val compare = instructions[index]
            if (!compare.isOpcode("IF_LE")) return@firstOrNull false
            val registers = compare as TwoRegisterInstruction
            if (registers.registerA != length) return@firstOrNull false
            val cut = instructions[index + 1]
                .invokeRegisters("Ljava/lang/CharSequence;->subSequence(II)Ljava/lang/CharSequence;")
                ?: return@firstOrNull false
            if (cut.size != 3 || cut[0] != source || cut[2] != registers.registerB) return@firstOrNull false
            limitRegister = registers.registerB
            true
        }
        if (compareIndex == null) {
            logger.warning("Clipboard truncation pattern not found for $version, text limit NOT applied")
            return@execute
        }

        method.addInstruction(compareIndex, "const v$limitRegister, $CLIPBOARD_TEXT_LIMIT")
        logger.info("Clipboard text limit raised to $CLIPBOARD_TEXT_LIMIT for $version")
        limitClipboardCardPreview(binder, builder.returnType)
    }
}

private const val COMMIT_TEXT =
    "Landroid/view/inputmethod/InputConnection;->commitText(Ljava/lang/CharSequence;I)Z"
private const val LARGE_COMMIT_TEXT =
    "Lcom/akshaykadam/pixelboard/extension/clipboard/GboardClipboardLargePasteRuntime;->" +
        "commitText(Landroid/view/inputmethod/InputConnection;Ljava/lang/CharSequence;I)Z"

private fun BytecodePatchContext.redirectLargeCommits() {
    val owners = mutableListOf<String>()
    classDefByOrNull { classDef ->
        // The extension itself must keep calling the real commitText, or it would recurse.
        if (!classDef.type.startsWith("Lcom/akshaykadam/") &&
            classDef.methods.any { method ->
                method.implementation?.instructions?.any { it.invokeRegisters(COMMIT_TEXT) != null } == true
            }
        ) {
            owners.add(classDef.type)
        }
        false
    }

    var count = 0
    owners.forEach { owner ->
        mutableClassDefBy(owner).methods.forEach methods@{ method ->
            val instructions = method.implementation?.instructions ?: return@methods
            for (index in instructions.indices) {
                val instruction = instructions[index]
                val registers = instruction.invokeRegisters(COMMIT_TEXT) ?: continue
                val call = if (instruction is Instruction3rc) {
                    "invoke-static/range {v${registers.first()} .. v${registers.last()}}"
                } else {
                    "invoke-static {${registers.joinToString { "v$it" }}}"
                }
                method.replaceInstruction(index, "$call, $LARGE_COMMIT_TEXT")
                count++
            }
        }
    }
    Logger.getLogger("ClipboardTextLimit").info("Redirected $count commitText calls")
}

private fun BytecodePatchContext.limitClipboardCardPreview(binder: GboardMethodTarget, clipboardItemType: String) {
    val method = findMutableMethodOrNull(binder) ?: return
    val implementation = method.implementation ?: return
    val is1883 = binder.ownerDescriptor == "Lfsc;" || binder.ownerDescriptor == "Lfse;"
    if (implementation.registerCount != if (is1883) 16 else 15) return
    val clip = if (is1883) 2 else 3
    val text = if (is1883) 14 else 13
    val instructions = implementation.instructions
    val textIndex = (0 until instructions.size - 5).firstOrNull { index ->
        instructions[index].isInvoke("INVOKE_VIRTUAL", "$clipboardItemType->i()Ljava/lang/String;", clip) &&
            instructions[index + 1].isRegisterOperation("MOVE_RESULT_OBJECT", text) &&
            instructions[index + 2].isInvoke(
                "INVOKE_STATIC", "Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z", text,
            ) &&
            instructions[index + 3].isRegisterOperation("MOVE_RESULT", 0) &&
            instructions[index + 4].isRegisterOperation("IF_NEZ", 0) &&
            instructions[index + 5].isInvoke("INVOKE_VIRTUAL", "$clipboardItemType->m()Z", clip)
    } ?: return

    // Bound the text handed to TextView. The card's click listener still holds the full clip item.
    method.addInstructions(
        textIndex + 5,
        """
            invoke-virtual {p1}, Ljava/lang/String;->length()I
            move-result v0
            const/16 v1, $CLIPBOARD_CARD_PREVIEW_LIMIT
            invoke-static {v0, v1}, Ljava/lang/Math;->min(II)I
            move-result v0
            invoke-virtual {p1, v7, v0}, Ljava/lang/String;->substring(II)Ljava/lang/String;
            move-result-object p1
        """.trimIndent(),
    )
}
