import groovy.json.JsonSlurper
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.ponytojas.couch"
    defaultConfig {
        applicationId = "dev.ponytojas.couch"
        // The Sony TV is 32-bit ARM only; other ABIs just add stored native libs.
        ndk { abiFilters += "armeabi-v7a" }
    }
    packaging {
        resources.excludes +=
            setOf(
                "META-INF/androidx/**", // per-library licence copies
                "META-INF/*.version",
                "**/*.kotlin_builtins", // only read by kotlin-reflect, which is not used
                "DebugProbesKt.bin",
            )
    }
    buildFeatures { compose = true }
    lint { disable += setOf("ConfigurationScreenWidthHeight", "ChromeOsAbiSupport") }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.runtime)
    implementation(libs.activity.compose)
    implementation(libs.profileinstaller)
    testImplementation(libs.junit)
}

// ---------------------------------------------------------------------------------------------
// Design tokens: tokens.json of the style named in CLAUDE.md -> Kotlin `Tokens` + res tokens.xml.
// Project override design/styles/<style>/tokens.json wins over the global style library.
// Token px are on a 1920x1080 canvas; conversion to dp happens in one place (ui/Canvas.kt).
// ---------------------------------------------------------------------------------------------
val styleName = "tvos-glass"
val tokensFile: File =
    rootProject.file("design/styles/$styleName/tokens.json").takeIf { it.exists() }
        ?: File(
            System.getProperty("user.home"),
            ".claude/skills/design-styles/styles/$styleName/tokens.json",
        )

@CacheableTask
abstract class GenerateTokens : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val tokens: RegularFileProperty

    @get:OutputDirectory abstract val kotlinOut: DirectoryProperty

    @get:OutputDirectory abstract val resOut: DirectoryProperty

    private fun px(v: Any?): Float {
        val s = v.toString().trim()
        return if (s == "0") 0f else s.removeSuffix("px").trim().toFloat()
    }

    private fun name(key: String) = if (key[0].isDigit()) "x$key" else key

    private fun colorLong(v: String): Pair<String, String> {
        val s = v.trim()
        val argb: Long
        if (s.startsWith("#")) {
            argb = 0xFF000000L or s.substring(1).toLong(16)
        } else {
            val p = s.substringAfter("(").substringBefore(")").split(",").map { it.trim() }
            val a = Math.round(p[3].toFloat() * 255).toLong()
            argb = (a shl 24) or (p[0].toLong() shl 16) or (p[1].toLong() shl 8) or p[2].toLong()
        }
        val hex = "%08X".format(argb)
        return "0x$hex" to "#" + hex.substring(2).lowercase()
    }

    private fun em(v: String) = if (v == "0") 0f else v.removeSuffix("em").toFloat()

    @TaskAction
    fun generate() {
        val file = tokens.get().asFile
        val sha =
            MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes())
                .joinToString("") { "%02x".format(it) }
                .take(16)
        @Suppress("UNCHECKED_CAST") val root = JsonSlurper().parse(file) as Map<String, Any?>

        @Suppress("UNCHECKED_CAST") fun obj(k: String) = root[k] as Map<String, Any?>
        val sb = StringBuilder()
        sb.appendLine(
            "// GENERATED from ${root["\$style"]} tokens.json (sha256 $sha). Do not edit."
        )
        sb.appendLine("@file:Suppress(\"unused\", \"MagicNumber\")")
        sb.appendLine()
        sb.appendLine("package dev.ponytojas.couch.gen")
        sb.appendLine()
        sb.appendLine("import androidx.compose.animation.core.CubicBezierEasing")
        sb.appendLine("import androidx.compose.ui.graphics.Color")
        sb.appendLine()
        sb.appendLine("/** Canvas size in token px (1920x1080 design canvas). */")
        sb.appendLine("class PxSize(val w: Float, val h: Float)")
        sb.appendLine()
        sb.appendLine("/** CSS-like shadow in canvas px. */")
        sb.appendLine(
            "class ShadowSpec(val dx: Float, val dy: Float, val blur: Float, val color: Color)"
        )
        sb.appendLine()
        sb.appendLine("object Tokens {")
        sb.appendLine("    const val STYLE_HASH = \"$sha\"")
        // colours (dark palette only: the home screen is dark always)
        sb.appendLine("    object Palette {")
        @Suppress("UNCHECKED_CAST") val dark = obj("color")["dark"] as Map<String, String>
        dark.forEach { (k, v) ->
            sb.appendLine("        val ${name(k)} = Color(${colorLong(v).first})")
        }
        sb.appendLine("    }")
        sb.appendLine("    object Type {")
        @Suppress("UNCHECKED_CAST") val type = obj("type")
        @Suppress("UNCHECKED_CAST") val scale = type["scale"] as Map<String, String>
        scale.forEach { (k, v) -> sb.appendLine("        const val ${name(k)} = ${px(v)}f") }
        @Suppress("UNCHECKED_CAST") val weight = type["weight"] as Map<String, Any?>
        weight.forEach { (k, v) -> sb.appendLine("        const val weight_${name(k)} = $v") }
        @Suppress("UNCHECKED_CAST") val lh = type["lineHeight"] as Map<String, Any?>
        lh.forEach { (k, v) -> sb.appendLine("        const val lineHeight_${name(k)} = ${v}f") }
        @Suppress("UNCHECKED_CAST") val tr = type["tracking"] as Map<String, String>
        tr.forEach { (k, v) -> sb.appendLine("        const val tracking_${name(k)} = ${em(v)}f") }
        sb.appendLine("    }")
        sb.appendLine("    object Space {")
        @Suppress("UNCHECKED_CAST") val space = obj("space") as Map<String, String>
        space.forEach { (k, v) -> sb.appendLine("        const val s$k = ${px(v)}f") }
        sb.appendLine("    }")
        sb.appendLine("    object Border {")
        @Suppress("UNCHECKED_CAST") val border = obj("border") as Map<String, String>
        border.forEach { (k, v) -> sb.appendLine("        const val ${name(k)} = ${px(v)}f") }
        sb.appendLine("    }")
        sb.appendLine("    object Radius {")
        @Suppress("UNCHECKED_CAST") val radius = obj("radius") as Map<String, String>
        radius.forEach { (k, v) -> sb.appendLine("        const val ${name(k)} = ${px(v)}f") }
        sb.appendLine("    }")
        sb.appendLine("    object Shadow {")
        @Suppress("UNCHECKED_CAST") val shadow = obj("shadow") as Map<String, String>
        shadow.forEach { (k, v) ->
            if (v == "none") {
                sb.appendLine("        val ${name(k)} = ShadowSpec(0f, 0f, 0f, Color(0x00000000))")
            } else {
                val color = v.substring(v.indexOf("rgba"))
                val nums =
                    v.substring(0, v.indexOf("rgba")).trim().split(Regex("\\s+")).map { px(it) }
                sb.appendLine(
                    "        val ${name(k)} = ShadowSpec(${nums[0]}f, ${nums[1]}f, ${nums[2]}f, " +
                        "Color(${colorLong(color).first}))"
                )
            }
        }
        sb.appendLine("    }")
        sb.appendLine("    object Motion {")
        @Suppress("UNCHECKED_CAST") val motion = obj("motion")
        @Suppress("UNCHECKED_CAST") val dur = motion["duration"] as Map<String, String>
        dur.forEach { (k, v) ->
            sb.appendLine("        const val ${name(k)} = ${v.removeSuffix("ms").toInt()}")
        }
        @Suppress("UNCHECKED_CAST") val easing = motion["easing"] as Map<String, String>
        easing.forEach { (k, v) ->
            val c =
                v.substringAfter("(").substringBefore(")").split(",").map { it.trim().toFloat() }
            sb.appendLine(
                "        val ${name(k)}Easing = CubicBezierEasing(${c.joinToString("f, ")}f)"
            )
        }
        sb.appendLine("        const val focusScale = ${motion["focusScale"]}f")
        sb.appendLine(
            "        const val focusTiltDeg = ${motion["focusTilt"].toString().removeSuffix("deg")}f"
        )
        sb.appendLine("    }")
        sb.appendLine("    object Layout {")
        @Suppress("UNCHECKED_CAST") val layout = obj("layout")
        layout.forEach { (k, v) ->
            when {
                v is Number && v.toDouble() == Math.floor(v.toDouble()) && k == "columns" ->
                    sb.appendLine("        const val $k = ${v.toInt()}")
                v is Number -> sb.appendLine("        const val $k = ${v}f")
                v.toString().trim().contains(" ") ->
                    sb.appendLine(
                        "        val $k = PxSize(" +
                            v.toString().trim().split(Regex("\\s+")).joinToString(", ") {
                                "${px(it)}f"
                            } +
                            ")"
                    )
                v.toString().trim().let { it == "0" || it.endsWith("px") } ->
                    sb.appendLine("        const val $k = ${px(v)}f")
                else -> sb.appendLine("        const val $k = \"$v\"")
            }
        }
        sb.appendLine("    }")
        sb.appendLine("}")
        val out = kotlinOut.get().asFile.resolve("dev/ponytojas/couch/gen")
        out.mkdirs()
        out.resolve("Tokens.kt").writeText(sb.toString())

        val res = resOut.get().asFile.resolve("values")
        res.mkdirs()
        res.resolve("tokens.xml")
            .writeText(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n" +
                    "    <color name=\"token_bg\">${colorLong(dark["bg"]!!).second}</color>\n</resources>\n"
            )
    }
}

val generateTokens =
    tasks.register<GenerateTokens>("generateTokens") {
        tokens.set(tokensFile)
        kotlinOut.set(layout.buildDirectory.dir("generated/tokens/kotlin"))
        resOut.set(layout.buildDirectory.dir("generated/tokens/res"))
    }

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            generateTokens,
            GenerateTokens::kotlinOut,
        )
        variant.sources.res?.addGeneratedSourceDirectory(generateTokens, GenerateTokens::resOut)
    }
}

// ---------------------------------------------------------------------------------------------
// Token guard: UI code must take colours, sizes and durations from `Tokens`. Fails `check` on
// hard-coded colours, dp/sp literals and ms literals outside the generated file.
// Allowlist: 0.dp / 0.sp, float literals such as 1f, Color.Transparent, plain Int literals.
// ---------------------------------------------------------------------------------------------
val checkTokens =
    tasks.register("checkTokens") {
        val sources = fileTree("src/main/kotlin") { include("**/*.kt") }
        inputs.files(sources)
        doLast {
            val rules =
                listOf(
                    "hard-coded colour" to
                        Regex(
                            """Color\(\s*0x|Color\(\s*\d|Color\.(Red|Green|Blue|Black|White|Gray|Grey|DarkGray|LightGray|Yellow|Cyan|Magenta)\b|\bColor\.(argb|rgb|parseColor)\b|Color\.valueOf"""
                        ),
                    "dp/sp literal" to Regex("""(?<![\w.])\d+(\.\d+)?\s*\.?(dp|sp)\b"""),
                    "ms literal" to
                        Regex(
                            """tween\(\s*\d|durationMillis\s*=\s*\d|\bdelay\(\s*\d|\d\s*\.(milliseconds|seconds)\b|\b\d+\s*ms\b"""
                        ),
                )
            val failures = mutableListOf<String>()
            sources.files.sorted().forEach { f ->
                f.readLines().forEachIndexed { i, line ->
                    val code = line.substringBefore("//")
                    rules.forEach { (label, re) ->
                        re.findAll(code).forEach { m ->
                            val isZero = Regex("""^0(\.0)?\s*\.?(dp|sp)$""").matches(m.value.trim())
                            if (!isZero) {
                                failures +=
                                    "${f.relativeTo(projectDir)}:${i + 1}: $label `${m.value}`"
                            }
                        }
                    }
                }
            }
            if (failures.isNotEmpty()) {
                throw GradleException(
                    "Token guard failed (use generated Tokens):\n" + failures.joinToString("\n")
                )
            }
        }
    }

tasks.named("check") { dependsOn(checkTokens) }
