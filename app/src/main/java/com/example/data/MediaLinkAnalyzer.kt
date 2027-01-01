package com.example.data

import com.example.data.detectors.DetectionResult
import com.example.data.detectors.InspectionStep
import com.example.data.detectors.MediaDetectionEngine

/**
 * Facade preserved for backwards compatibility; delegates to [MediaDetectionEngine].
 */
class MediaLinkAnalyzer(
    private val engine: MediaDetectionEngine = MediaDetectionEngine()
) {
    suspend fun inspectStructured(
        rawInput: String,
        onStepUpdate: (List<InspectionStep>) -> Unit = {}
    ): Result<DetectionResult> = engine.inspect(rawInput, onStepUpdate)

    suspend fun analyze(rawInput: String): Result<AnalysisResult> {
        return engine.inspect(rawInput).map { detection ->
            AnalysisResult(
                pageTitle = detection.metadata.title,
                originalUrl = detection.metadata.finalUrl.ifBlank { detection.metadata.sourceUrl },
                items = detection.items,
                isDirectFile = detection.isDirectFile,
                platformInfo = if (!detection.isDownloadEligible) {
                    PlatformLinkInfo(
                        platform = detection.platform,
                        title = detection.metadata.title,
                        author = detection.metadata.authorOrChannel,
                        thumbnailUrl = detection.metadata.thumbnailUrl,
                        officialNote = detection.explanationMessage
                            ?: detection.errorInfo?.userMessage
                            ?: "Direct download is not supported for this link."
                    )
                } else null
            )
        }
    }
}
