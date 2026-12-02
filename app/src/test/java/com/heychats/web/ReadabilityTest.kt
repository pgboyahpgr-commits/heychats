package com.heychats.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadabilityTest {

    @Test
    fun keepsArticleParagraphsAndDropsChrome() {
        val html = """
            <html><body>
              <nav><a href="/">Home</a> <a href="/about">About Us</a></nav>
              <header><h1>Site Name</h1></header>
              <article>
                <h1>How diffusion models work</h1>
                <p>Diffusion models learn to reverse a gradual noising process, which lets them generate images from pure noise.</p>
                <p>At inference time the model predicts the noise at each step and subtracts it, guided by a text embedding.</p>
                <p>Latent diffusion runs this process in a compressed space, which is what makes it affordable on a phone.</p>
              </article>
              <footer>Copyright 2026 Example</footer>
              <script>var tracking = true;</script>
            </body></html>
        """.trimIndent()

        val text = Readability.extract(html, 4000)
        assertNotNull(text)
        assertTrue(text!!.contains("reverse a gradual noising process"))
        assertTrue(text.contains("compressed space"))
        assertFalse(text.contains("Copyright 2026"))
        assertFalse(text.contains("tracking"))
        assertFalse(text.contains("About Us"))
    }

    @Test
    fun fallsBackToParagraphsWhenNoArticle() {
        val html = """
            <div class="cookie">We use cookies. Accept all?</div>
            <div class="body">
              <p>Kotlin coroutines let you write asynchronous code that reads like sequential code, without callback nesting.</p>
              <p>Structured concurrency ties every coroutine to a scope, so cancellation and errors propagate predictably.</p>
            </div>
        """.trimIndent()

        val text = Readability.extract(html, 4000)
        assertNotNull(text)
        assertTrue(text!!.contains("structured concurrency") || text.contains("Structured concurrency"))
        assertFalse(text.contains("Accept all"))
    }

    @Test
    fun returnsNullForBodylessPage() {
        val html = "<html><body><script>var x = 1;</script><nav>Menu</nav></body></html>"
        assertTrue(Readability.extract(html) == null)
    }
}
