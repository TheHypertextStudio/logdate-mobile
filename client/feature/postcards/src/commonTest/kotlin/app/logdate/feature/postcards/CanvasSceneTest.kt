package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.ui.CanvasScene
import app.logdate.feature.postcards.ui.SceneBackground
import app.logdate.feature.postcards.ui.SceneElement
import app.logdate.feature.postcards.ui.toward
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class CanvasSceneTest {
    private val words = CanvasElement.Text(Uuid.random(), "Mirror Lake", "caveat", "#333333", 24f, transform = ElementTransform(x = 100f))

    @Test
    fun `an item that moved glides to its new place`() {
        val moved = words.copy(transform = ElementTransform(x = 300f))

        val halfway = scene(words).toward(scene(moved), 0.5f)

        assertEquals(200f, halfway.find(words.id)?.transform?.x)
        assertEquals(1f, halfway.elements.single().opacity)
    }

    @Test
    fun `an item that was removed fades out where it was`() {
        val halfway = scene(words).toward(scene(), 0.5f)

        assertEquals(0.5f, halfway.elements.single().opacity)
        assertEquals(words, halfway.elements.single().element)
        assertNull(scene(words).toward(scene(), 1f).elements.firstOrNull { it.opacity > 0f })
    }

    @Test
    fun `a new slide opens at the end`() {
        val opening = scene(count = 2).toward(scene(count = 3), 0.5f)

        assertEquals(3, opening.slides.size)
        assertEquals(2.5f * WIDTH, opening.whole.width)
    }

    @Test
    fun `it comes to rest exactly as the document says`() {
        val target = scene(words, count = 3)

        val settled = scene(count = 2).toward(target, 1f)

        assertEquals(target.slides, settled.slides)
        assertEquals(target.elements, settled.elements)
    }

    private fun scene(
        vararg elements: CanvasElement,
        count: Int = 1,
    ): CanvasScene {
        val slides = List(count) { CanvasArea(it * WIDTH, 0f, (it + 1) * WIDTH, HEIGHT) }
        return CanvasScene(
            slides = slides,
            whole = CanvasArea(0f, 0f, count * WIDTH, HEIGHT),
            elements = elements.map { SceneElement(it) },
            drawing = emptyList(),
            backgrounds = listOf(SceneBackground(CanvasBackground.SolidColor("#FFFFFF"))),
        )
    }

    private companion object {
        const val WIDTH = 400f
        const val HEIGHT = 500f
    }
}
