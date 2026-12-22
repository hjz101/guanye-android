package com.novelreader.app.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalEpubParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeZip(name: String, entries: Map<String, String>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for ((path, content) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `LocalEpubParser parses EPUB3 NAV, OPF metadata, spine, and XHTML text cleanly`() {
        val epubZip = writeZip(
            "sample.epub",
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>灰雾手记</dc:title>
                        <dc:creator>爱潜水的乌贼</dc:creator>
                        <dc:description>蒸汽与机械的浪潮中，谁能触及非凡？</dc:description>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="nav"/>
                        <itemref idref="ch1"/>
                        <itemref idref="ch2"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <nav epub:type="toc">
                          <ol>
                            <li><a href="text/ch1.xhtml">第一章 绯红</a></li>
                            <li><a href="text/ch2.xhtml">第二章 占卜</a></li>
                          </ol>
                        </nav>
                      </body>
                    </html>
                """.trimIndent(),
                "OEBPS/text/ch1.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <head><style>p { color: red; }</style></head>
                      <body>
                        <h1>第一章 绯红</h1>
                        <p>第一段文字。<br/>换行后的第二句。</p>
                        <div>第三段<ruby>绯红<rt>feihong</rt></ruby>之月。</div>
                      </body>
                    </html>
                """.trimIndent(),
                "OEBPS/text/ch2.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <body><p>第二章正文内容。</p></body>
                    </html>
                """.trimIndent()
            )
        )

        val extractDir = File(tempFolder.root, "extracted-sample")
        val parsed = LocalEpubParser.extractAndParse(epubZip, extractDir)

        assertEquals("灰雾手记", parsed.title)
        assertEquals("爱潜水的乌贼", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertEquals(listOf("第一章 绯红", "第二章 占卜"), parsed.chapters.map { it.title })

        val ch1Text = LocalEpubParser.readChapterPlainText(extractDir, parsed.chapters[0].url)
        assertEquals("第一章 绯红\n第一段文字。\n换行后的第二句。\n第三段绯红之月。", ch1Text)
        assertEquals("第二章正文内容。", LocalEpubParser.readChapterPlainText(extractDir, parsed.chapters[1].url))
    }

    @Test
    fun `LocalEpubParser blocks zip-slip path traversal entries`() {
        val maliciousZip = writeZip(
            "zipslip.epub",
            mapOf(
                "META-INF/container.xml" to "<container/>",
                "../../evil.txt" to "pwned"
            )
        )

        val extractDir = File(tempFolder.root, "extracted-evil")
        try {
            LocalEpubParser.extractAndParse(maliciousZip, extractDir)
            fail("Expected EpubParseException for zip-slip entry")
        } catch (expected: EpubParseException) {
            assertTrue(expected.message.orEmpty().contains("超出"))
        }
    }
}
