package app.logdate.feature.postcards.fakes

import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.ui.CanvasGuideSettings
import kotlinx.coroutines.flow.MutableStateFlow

class FakeCanvasGuideSettings(
    initial: Set<CanvasGuide> = CanvasGuide.default,
) : CanvasGuideSettings {
    override val guides = MutableStateFlow(initial)

    override suspend fun set(guides: Set<CanvasGuide>) {
        this.guides.value = guides
    }
}
