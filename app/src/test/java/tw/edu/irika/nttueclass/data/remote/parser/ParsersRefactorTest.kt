package tw.edu.irika.nttueclass.data.remote.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.domain.model.MaterialType
import tw.edu.irika.nttueclass.domain.model.TaskType

class ParsersRefactorTest {

    @Test
    fun timetableParser_handlesThHeaderWithoutDroppingMonday_andMultiCharChineseNumerals() {
        assertEquals(11, TimetableHtmlParser.parsePeriodNumber("第十一節"))
        assertEquals(12, TimetableHtmlParser.parsePeriodNumber("第十二節"))
        assertEquals(13, TimetableHtmlParser.parsePeriodNumber("第十三節"))
        assertEquals(14, TimetableHtmlParser.parsePeriodNumber("第十四節"))
        assertEquals(11, TimetableHtmlParser.parsePeriodNumber("第 11 節"))
        assertEquals(10, TimetableHtmlParser.parsePeriodNumber("第十節"))
        assertEquals(1, TimetableHtmlParser.parsePeriodNumber("第一節"))

        val html = """
            <table id="myTimeTable">
              <thead>
                <tr><th>節次</th><th>週一</th><th>週二</th></tr>
              </thead>
              <tbody>
                <tr>
                  <th>第十一節</th>
                  <td><a href="/course/21187">化學實驗</a><div class="fs-hint">理工C303 / 老師: 朱見和</div></td>
                  <td>-</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val slots = TimetableHtmlParser.parse(html)
        assertEquals(1, slots.size)
        assertEquals(1, slots[0].dayOfWeek) // Monday MUST NOT be dropped!
        assertEquals(11, slots[0].periodNumber)
        assertEquals("21187", slots[0].courseId)
        assertEquals("化學實驗", slots[0].courseName)
    }

    @Test
    fun courseParser_extractsCourseInfoIdAndSkipsTablePollutionWhenCardsExist() {
        val html = """
            <div class="fs-caption">
              <div class="fs-label"><a href="/course/info/21187">化學實驗(三)</a></div>
              <div class="fs-hint"><div>老師: 朱見和</div></div>
            </div>
            <table class="table">
              <tr><td>1</td><td><a href="/bulletin/999">假課程公告</a></td><td>王小明</td></tr>
            </table>
        """.trimIndent()

        val courses = CourseHtmlParser.parse(html)
        assertEquals(1, courses.size)
        assertEquals("21187", courses[0].id)
        assertEquals("化學實驗(三)", courses[0].name)
        assertEquals("朱見和", courses[0].instructor)
    }

    @Test
    fun announcementParser_formosaSoftColumnsAndCollisionFreeIds() {
        val html = """
            <table class="table custom">
              <thead>
                <tr class="fs-th">
                  <th>項次</th><th>標題</th><th>發表人</th><th>人氣</th><th>討論</th><th>更新時間</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td class="col-no">1</td>
                  <td><a href="/course/bulletin/view/555">期中考注意事項</a></td>
                  <td class="col-name">朱見和</td>
                  <td class="col-num">248</td>
                  <td class="col-num">0</td>
                  <td class="col-date">10-21</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val c1 = AnnouncementHtmlParser.parse(html, defaultCourseId = "21187", defaultCourseName = "化學實驗")
        val c2 = AnnouncementHtmlParser.parse(html, defaultCourseId = "22000", defaultCourseName = "微積分")

        assertEquals(1, c1.size)
        assertEquals("化學實驗", c1[0].courseName) // preserves defaultCourseName
        assertEquals("朱見和", c1[0].author)
        assertEquals("10-21", c1[0].date) // NOT view count 248!
        assertTrue(c1[0].url.endsWith("/course/bulletin/view/555"))
        assertEquals("21187_555", c1[0].id)
        assertFalse(c1[0].id == c2[0].id) // no cross-course collision
    }

    @Test
    fun taskParser_scopesThPerTable_fallsBackFromEmptyLayoutTable_andBuildsCompositeId() {
        val html = """
            <table class="layout">
              <tr><th>標題</th></tr>
              <tr><td></td></tr>
            </table>
            <div class="homework-item">
              <a href="/course/homework/view/42">實驗報告一</a>
              <span class="due-date">2026-11-01 23:59</span>
              <span class="status">未繳</span>
            </div>
        """.trimIndent()

        val hw = TaskHtmlParser.parse(html, defaultCourseId = "21187", defaultCourseName = "化學實驗", defaultType = TaskType.ASSIGNMENT)
        val quiz = TaskHtmlParser.parse(html, defaultCourseId = "21187", defaultCourseName = "化學實驗", defaultType = TaskType.QUIZ)

        assertEquals(1, hw.size)
        assertEquals("21187_ASSIGNMENT_42", hw[0].id)
        assertEquals("21187_QUIZ_42", quiz[0].id)
        assertFalse(hw[0].id == quiz[0].id)
    }

    @Test
    fun courseMaterialParser_mapsIconClassesAndPreservesMediaDocUrl() {
        val html = """
            <table id="materialListTable" class="table custom">
              <thead>
                <tr class="fs-th"><th>項次</th><th>標題</th><th>發表人</th><th>人氣</th><th>討論</th><th>更新時間</th></tr>
              </thead>
              <tbody>
                <tr>
                  <td class="col-no">1</td>
                  <td><a href="/media/doc/183640"><span class="fs-iconfont far fa-file-powerpoint"></span> <span class="text">實驗 10</span></a></td>
                  <td class="col-name">朱見和</td>
                  <td class="col-num">3</td>
                  <td class="col-num">0</td>
                  <td class="col-date">09-12</td>
                </tr>
                <tr>
                  <td class="col-no">2</td>
                  <td><a href="/media/doc/183999"><span class="fs-iconfont far fa-file-pdf"></span> <span class="text">講義下載</span></a></td>
                  <td class="col-name">助教</td>
                  <td class="col-num">10</td>
                  <td class="col-num">0</td>
                  <td class="col-date">09-15</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val materials = CourseMaterialParser.parseHtml("21187", html)
        assertEquals(2, materials.size)
        assertEquals(MaterialType.SLIDES, materials[0].type)
        assertTrue(materials[0].downloadUrl.endsWith("/media/doc/183640"))
        assertEquals("09-12", materials[0].uploadDate)
        assertEquals(MaterialType.PDF, materials[1].type)
    }

    @Test
    fun itemDetailHtmlParser_extractsCleanTextAndResolvedAttachments() {
        val html = """
            <html>
              <body>
                <div id="fs-content">
                  <div class="breadcrumb">首頁 / 公告</div>
                  <div class="fs-text">
                    <p>第一段內容說明</p>
                    <p>第二段注意事項<br/>請準時繳交</p>
                    <div class="fs-attach">
                      <a href="/sys/read_attach/12345/report.pdf">report.pdf</a> (2.5 MB)
                    </div>
                  </div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val detail = ItemDetailHtmlParser.parse(html, "https://eclass2.nttu.edu.tw/course/bulletin/view/555")
        assertTrue(detail.content.contains("第一段內容說明"))
        assertTrue(detail.content.contains("請準時繳交"))
        assertFalse(detail.content.contains("首頁 / 公告"))
        assertEquals(1, detail.attachments.size)
        assertEquals("report.pdf", detail.attachments[0].name)
        assertEquals("https://eclass2.nttu.edu.tw/sys/read_attach/12345/report.pdf", detail.attachments[0].url)
        assertEquals("2.5 MB", detail.attachments[0].sizeText)
        assertEquals("application/pdf", detail.attachments[0].mimeType)
    }
}
