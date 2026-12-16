package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import eu.europa.ted.eforms.NoticeDocument;
import eu.europa.ted.eforms.viewer.generator.XslGenerator;
import eu.europa.ted.eforms.viewer.util.xml.TranslationUriResolver;
import eu.europa.ted.efx.EfxTranslator;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.QName;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XPathCompiler;
import net.sf.saxon.s9api.XPathSelector;
import net.sf.saxon.s9api.XdmAtomicValue;

/**
 * Displays the values of fields that a notice withholds from publication. The published notice holds a
 * masking value in their place; the Notice Viewer displays the label "undisclosed" instead of the
 * value of a masked field, and displays every other value, and the rest of the line, as it is. A
 * value that holds several elements of a field is replaced as a whole when any of them is masked. A
 * line that names fields after MASKED displays its caption with the label "undisclosed" when any
 * of these fields is masked.
 *
 * <p>
 * The test notice withholds the tender values and the information about economic operators. The value
 * of tender TEN-0001 and the name, internet address and size of the tenderer ORG-0011 are masked. The
 * buyer ORG-0001, the tenderer ORG-0008 and the other tenders keep their values.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class WithholdableFieldsTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "29_can_24_withheld-test.xml");

  private static final String UNDISCLOSED = "undisclosed";

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testAMaskedValue_IsUndisclosed() throws Exception {
    final List<String> values = values(render("BT-720-Tender", "$value", "en", notice()));
    assertEquals(List.of(UNDISCLOSED, "9,999,999.99 Euro"), values);
  }

  @Test
  void testTheLabelUndisclosed_IsInABox() throws Exception {
    final Element body = render("BT-720-Tender", "Value: $value", "en", notice());
    assertEquals(List.of(UNDISCLOSED),
        body.select(".main .undisclosed").stream().map(Element::text).collect(Collectors.toList()),
        body.html());
  }

  @Test
  void testTheValuesOfOtherOrganisations_AreDisplayed() throws Exception {
    final List<String> values =
        values(render("BT-500-Organization-Company", "$value", "en", notice()));
    // Only the tenderer ORG-0011 is masked. A real notice masks the names of all its tenderers;
    // the test notice masks one on purpose, to show that each organisation is checked on its own.
    assertTrue(values.contains("Financial Adinistration for ..."), values.toString());
    assertTrue(values.contains("Gyro Soft SA"), values.toString());
    assertEquals(1, values.stream().filter(UNDISCLOSED::equals).count(), values.toString());
    assertFalse(values.contains("unpublished"), values.toString());
  }

  @Test
  void testAnOrganisationSelectedByAPredicate_IsUndisclosedOnlyWhenItsOwnNameIsMasked()
      throws Exception {
    // Another organisation's name is masked; the review organisation ORG-0005's is not.
    final Element body = render("ND-Root",
        "${BT-500-Organization-Company[OPT-200-Organization-Company == 'ORG-0005']}"
            + "/${BT-500-Organization-Company[OPT-200-Organization-Company == 'ORG-0011']}",
        "en", notice());
    assertEquals(List.of("Pub Proc Appeal Adm/" + UNDISCLOSED), values(body));
  }

  @Test
  void testATenderSelectedByAPredicate_IsUndisclosedOnlyWhenItsOwnValueIsMasked()
      throws Exception {
    // The value of TEN-0001 is masked; the value of TEN-0002 is not. A real notice masks the values
    // of all its tenders; the test notice masks one on purpose, to show that each tender is checked
    // on its own.
    final Element body = render("ND-Root",
        "${BT-720-Tender[OPT-321-Tender == 'TEN-0002']}/${BT-720-Tender[OPT-321-Tender == 'TEN-0001']}",
        "en", notice());
    assertEquals(List.of("9,999,999.99/" + UNDISCLOSED), values(body));
  }

  @Test
  void testTheLabelOfAMaskedCode_IsUndisclosed() throws Exception {
    final List<String> values =
        values(render("BT-165-Organization-Company", "#value", "en", notice()));
    assertEquals(List.of("Large", "Micro", "Medium", UNDISCLOSED), values);
  }

  /**
   * When the value of a field is read from a context that holds several of its elements, the whole
   * value is replaced as soon as one of these elements is masked: the names of all organisations
   * become one "undisclosed", the buyer's name included.
   */
  @Test
  void testSeveralElementsOfWhichOneIsMasked_AreUndisclosedTogether() throws Exception {
    final List<String> values =
        values(render("ND-Root", "${BT-500-Organization-Company}", "en", notice()));
    assertEquals(List.of(UNDISCLOSED), values);
  }

  /**
   * A notice published before its disclosure date still holds the masking values when it is
   * displayed after that date.
   */
  @Test
  void testAMaskedValueAfterTheDisclosureDate_IsStillUndisclosed() throws Exception {
    final NoticeDocument notice = new NoticeDocument(
        Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)
            .replace("2099-12-31+01:00", "2020-01-01+01:00"));
    final List<String> values = values(render("BT-720-Tender", "$value", "en", notice));
    assertEquals(List.of(UNDISCLOSED, "9,999,999.99 Euro"), values);
  }

  @Test
  void testTheLabel_IsInTheLanguageOfThePage() throws Exception {
    final List<String> values = values(render("BT-720-Tender", "$value", "fr", notice()));
    assertEquals("non divulgué", values.get(0));
  }

  @Test
  void testANoticeThatWithholdsNothing_DisplaysItsValuesAsTheyAre() throws Exception {
    final String xml = Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET);
    final int start = xml.indexOf("<efac:NoticeInformationNondisclosure>");
    final String end = "</efac:NoticeInformationNondisclosure>";
    final NoticeDocument notice = new NoticeDocument(
        xml.substring(0, start) + xml.substring(xml.indexOf(end) + end.length()));
    final List<String> values = values(render("BT-720-Tender", "$value", "en", notice));
    assertFalse(values.contains(UNDISCLOSED), values.toString());
    assertTrue(values.get(0).contains("-1"), values.toString());
  }

  @Test
  void testAMaskedValueInThePdf_IsUndisclosed() throws Exception {
    final String xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateString(SDK_VERSION, "WITH BT-720-Tender DISPLAY Tender value: $value;\n",
            XslGenerator.PDF, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final byte[] pdf = viewer().generatePdfBytes("en", "withheld-test", notice(), xsl);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      final String text = new PDFTextStripper().getText(document);
      // The rest of the line stays: the PDF prints the caption without its colon, and free-text
      // spaces may be other space characters.
      assertTrue(Pattern.compile("(?U)Tender value\\s+" + UNDISCLOSED).matcher(text).find(), text);
      assertTrue(Pattern.compile("(?U)Tender value\\s+9,999,999\\.99").matcher(text).find(), text);
      // The label is in its box, which prints it in bold, unlike the values around it.
      final List<String> fonts = new ArrayList<>();
      new PDFTextStripper() {
        @Override
        protected void writeString(final String string, final List<TextPosition> positions)
            throws IOException {
          final int at = string.indexOf(UNDISCLOSED);
          if (at >= 0) {
            fonts.add(positions.get(at).getFont().getName());
          }
          super.writeString(string, positions);
        }
      }.getText(document);
      assertEquals(1, fonts.size(), fonts.toString());
      assertTrue(fonts.get(0).endsWith("-Bold"), fonts.toString());
    }
  }

  @Test
  void testAMaskedValueInTheJson_IsUndisclosed() throws Exception {
    final String json = viewer().generateHtmlString("en", "withheld-test", notice(),
        EfxTranslator.translateTemplate(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR),
            SDK_VERSION, "json", "WITH BT-720-Tender DISPLAY $value;\n",
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS));
    final List<String> values = Jsoup.parse(jsonValue(json, "?body")).select("section").stream()
        .map(Element::text)
        .collect(Collectors.toList());
    assertEquals(List.of(UNDISCLOSED, "9,999,999.99 Euro"), values);
  }

  /**
   * The view template of the SDK for subtype 29 keeps the values that are not masked, and displays
   * the masked name of a tenderer as "undisclosed", for its winning tender as well as for its other
   * tender. The view template itself already replaces some masked values, such as the name and the
   * size of the masked organisation in section 8. For the winning tender, the template
   * roles-and-org-names names the tenderer after UNLESS MASKED; for the other tender, the name is
   * replaced by the Notice Viewer. The names of the other organisations, which the view template
   * reads through predicates, stay as they are. The Notice Viewer also replaces the buyer's name in
   * section 1.1: that line of the view template reads the names of all organisations, the masked
   * one included, and only displays the first one.
   */
  @Test
  void testTheViewTemplateOfTheNotice_ReplacesTheMaskedNameOfATenderer() throws Exception {
    final String html = viewer().generateHtmlString("en", "29", notice(), Files.readString(
        XslGenerator.Builder
            .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
            .build()
            .generateFile(SDK_VERSION, NoticeViewer.getEfxPath(SDK_VERSION, "29", SDK_ROOT_DIR),
                NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true),
        NoticeViewerConstants.DEFAULT_CHARSET));
    final List<String> main = values(Jsoup.parse(html).body());
    assertTrue(main.contains("Review organisation: Pub Proc Appeal Adm"), main.toString());
    assertTrue(main.contains("Leader of tendering party: Gyro Soft SA"), main.toString());
    assertTrue(main.contains("Official name: The best App Ltd."), main.toString());
    assertFalse(main.stream().anyMatch(line -> line.matches(".*: -1( .*)?")), main.toString());
    assertTrue(Collections.indexOfSubList(main, List.of("Name of the tendering party: Competitor",
        "Official name: " + UNDISCLOSED, "Tender:", "Tender identifier: REF JKL/0003-01")) >= 0,
        main.toString());
    // The winning tender: the template roles-and-org-names names the tenderer after UNLESS MASKED,
    // so its masked name is also displayed as "undisclosed", and no masking value is left.
    assertTrue(Collections.indexOfSubList(main, List.of("Name of the tendering party: Competitor",
        "Official name: " + UNDISCLOSED, "Tender:", "Tender identifier: REF GHI/0003-01")) >= 0,
        main.toString());
    assertFalse(main.stream().anyMatch(line -> line.contains("unpublished")), main.toString());
  }

  // #region Lines that name fields after MASKED ---------------------------------

  // The captions of the HTML tests have no spaces: the page writes the spaces of free text as other
  // space characters.

  @Test
  void testUnlessMasked_DisplaysTheCaptionWithUndisclosed_WhenTheFieldIsMasked()
      throws Exception {
    final List<String> values = values(renderLine("WITH BT-720-Tender UNLESS MASKED"
        + " BT-720-Tender DISPLAY Twice: ${BT-720-Tender * 2}", "en", notice()));
    assertEquals(List.of("Twice: " + UNDISCLOSED, "Twice: 19,999,999.98"),
        values);
  }

  @Test
  void testUnlessMasked_DisplaysUndisclosedInABox() throws Exception {
    final Element body = renderLine("WITH BT-720-Tender UNLESS MASKED BT-720-Tender"
        + " DISPLAY Twice: ${BT-720-Tender * 2}", "en", notice());
    assertEquals(List.of(UNDISCLOSED),
        body.select(".main .undisclosed").stream().map(Element::text).collect(Collectors.toList()),
        body.html());
    assertEquals(List.of("Twice", "Twice"),
        body.select(".main .caption").stream().map(Element::text).collect(Collectors.toList()),
        body.html());
  }

  @Test
  void testUnlessMasked_WithSeveralFields_IsUndisclosedWhenAnyOfThemIsMasked()
      throws Exception {
    // The rank of each tender is published; the value of tender TEN-0001 is masked.
    final List<String> values = values(renderLine("WITH BT-720-Tender UNLESS MASKED"
        + " BT-171-Tender, BT-720-Tender DISPLAY Rank: ${BT-171-Tender}", "en", notice()));
    assertEquals(List.of("Rank: " + UNDISCLOSED, "Rank: 4"), values);
  }

  @Test
  void testUnlessMasked_WithSeveralFields_IsUndisclosedWhenTheFirstIsMasked() throws Exception {
    final List<String> values = values(renderLine("WITH BT-720-Tender UNLESS MASKED"
        + " BT-720-Tender, BT-171-Tender DISPLAY Rank: ${BT-171-Tender}", "en", notice()));
    assertEquals(List.of("Rank: " + UNDISCLOSED, "Rank: 4"), values);
  }

  @Test
  void testUnlessMasked_OnABulletedLine() throws Exception {
    final Element body = renderLine("* WITH BT-720-Tender UNLESS MASKED BT-720-Tender"
        + " DISPLAY Twice: ${BT-720-Tender * 2}", "en", notice());
    assertEquals(List.of("Twice: " + UNDISCLOSED, "Twice: 19,999,999.98"),
        body.select(".main section.bulleted").stream().map(Element::text)
            .collect(Collectors.toList()));
  }

  @Test
  void testWhenMasked_InAHeading_DisplaysTheCaptionWithUndisclosed() throws Exception {
    final Element body = renderLine("1 WITH BT-720-Tender WHEN MASKED BT-720-Tender"
        + " DISPLAY Value OTHERWISE DISPLAY Value ${BT-720-Tender * 2}", "en", notice());
    final List<Element> headings = body.select(".main section.heading");
    assertEquals(2, headings.size(), body.html());
    assertEquals("Value: " + UNDISCLOSED, headings.get(0).text());
    assertEquals(List.of("Value"),
        headings.get(0).select(".caption").stream().map(Element::text).collect(Collectors.toList()));
    // The page writes the spaces of free text as other space characters.
    assertEquals("Value 19,999,999.98", headings.get(1).text().replaceAll("\\p{Zs}", " "));
  }

  @Test
  void testWhenMasked_InAHeadingOfThePdf_DisplaysTheCaptionWithUndisclosed() throws Exception {
    final String xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateString(SDK_VERSION, "1 WITH BT-720-Tender WHEN MASKED BT-720-Tender"
            + " DISPLAY Value OTHERWISE DISPLAY Value ${BT-720-Tender * 2};\n",
            XslGenerator.PDF, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final byte[] pdf = viewer().generatePdfBytes("en", "withheld-test", notice(), xsl);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      final String text = new PDFTextStripper().getText(document);
      assertTrue(Pattern.compile("(?U)Value:\\s+" + UNDISCLOSED).matcher(text).find(), text);
      assertTrue(Pattern.compile("(?U)Value\\s+19,999,999\\.98").matcher(text).find(), text);      // The bookmarks join the caption and its content as the heading does.
      final List<String> bookmarks = new ArrayList<>();
      for (PDOutlineItem item : document.getDocumentCatalog().getDocumentOutline().children()) {
        bookmarks.add(item.getTitle());
      }
      assertTrue(bookmarks.stream().anyMatch(title -> title.endsWith("Value: " + UNDISCLOSED)),
          bookmarks.toString());
    }
  }

  @Test
  void testWhenMasked_IsChosenBeforeTheOtherAlternatives() throws Exception {
    // The masked value -1 would otherwise be displayed as small.
    final List<String> values = values(renderLine("WITH BT-720-Tender WHEN MASKED"
        + " BT-720-Tender DISPLAY Size WHEN BT-720-Tender < 1000 DISPLAY Size: small"
        + " OTHERWISE DISPLAY Size: large", "en", notice()));
    // The condition with '<' is escaped in the style sheet.
    assertEquals(List.of("Size: " + UNDISCLOSED, "Size: large"), values);
  }

  @Test
  void testWhenMasked_WithNothingAfterDisplay_DisplaysUndisclosedAlone() throws Exception {
    final List<String> values = values(renderLine("WITH BT-720-Tender WHEN MASKED"
        + " BT-720-Tender DISPLAY OTHERWISE DISPLAY ${BT-720-Tender * 2}", "en", notice()));
    assertEquals(List.of(UNDISCLOSED, "19,999,999.98"), values);
  }

  @Test
  void testUnlessMasked_InThePdf_DisplaysTheCaptionWithUndisclosed() throws Exception {
    final String xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateString(SDK_VERSION, "WITH BT-720-Tender UNLESS MASKED BT-720-Tender"
            + " DISPLAY Twice the value: ${BT-720-Tender * 2};\n",
            XslGenerator.PDF, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final byte[] pdf = viewer().generatePdfBytes("en", "withheld-test", notice(), xsl);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      final String text = new PDFTextStripper().getText(document);
      assertTrue(Pattern.compile("(?U)Twice the value\\s+" + UNDISCLOSED).matcher(text).find(),
          text);
      assertTrue(Pattern.compile("(?U)Twice the value\\s+19,999,999\\.98").matcher(text).find(),
          text);
    }
  }

  @Test
  void testWhenMasked_InThePdf_IsChosenBeforeTheOtherAlternatives() throws Exception {
    final String xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateString(SDK_VERSION, "WITH BT-720-Tender WHEN MASKED BT-720-Tender"
            + " DISPLAY Size WHEN BT-720-Tender > 1000 DISPLAY Size: large"
            + " OTHERWISE DISPLAY Size: small;\n",
            XslGenerator.PDF, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final byte[] pdf = viewer().generatePdfBytes("en", "withheld-test", notice(), xsl);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      final String text = new PDFTextStripper().getText(document);
      assertTrue(Pattern.compile("(?U)Size\\s+" + UNDISCLOSED).matcher(text).find(), text);
      assertTrue(Pattern.compile("(?U)Size\\s+large").matcher(text).find(), text);
      assertFalse(text.contains("small"), text);
    }
  }

  // #endregion Lines that name fields after MASKED ------------------------------

  private static NoticeDocument notice() throws Exception {
    return new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET));
  }

  private static NoticeViewer viewer() {
    return NoticeViewer.Builder
        .create()
        .withXsltProfiler(false)
        .withEfxProfiler(false)
        .withUriResolver(new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR))
        .build();
  }

  /** The value at the path in the JSON, read with the XPath function parse-json. */
  private static String jsonValue(final String json, final String path) throws SaxonApiException {
    final XPathCompiler compiler = new Processor(false).newXPathCompiler();
    compiler.declareVariable(new QName("json"));
    final XPathSelector selector = compiler.compile("parse-json($json)" + path).load();
    selector.setVariable(new QName("json"), new XdmAtomicValue(json));
    return selector.evaluateSingle().getStringValue();
  }

  /**
   * The text of each line of the main section of a page that has no lines nested in it, in the
   * order of the page.
   */
  private static List<String> values(final Element body) {
    return body.select(".main section:not(:has(section))").stream()
        .map(Element::text)
        .collect(Collectors.toList());
  }

  /** Renders one template line with the given context and template for a notice, and returns the page. */
  private static Element render(final String context, final String template, final String language,
      final NoticeDocument notice) throws Exception {
    return renderLine("WITH " + context + " DISPLAY " + template, language, notice);
  }

  /** Renders one template line for a notice, and returns the page. */
  private static Element renderLine(final String line, final String language,
      final NoticeDocument notice) throws Exception {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "withheld-test", line + ";\n",
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final String html = viewer().generateHtmlString(language, "withheld-test", notice,
        Files.readString(xsl, NoticeViewerConstants.DEFAULT_CHARSET));
    return Jsoup.parse(html).body();
  }
}
