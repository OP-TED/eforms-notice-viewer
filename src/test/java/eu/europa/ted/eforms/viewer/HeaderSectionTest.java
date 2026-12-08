package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.xml.sax.SAXException;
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
import net.sf.saxon.s9api.XdmItem;

/**
 * Renders EFX 2 templates with a header section, as an HTML page and as JSON, and checks what the
 * header shows and that it changes nothing in the rest of the page.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class HeaderSectionTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testTheTitle_IsTheTitleOfThePage_AndTheRestIsInTheHeader() throws Exception {
    final Document html = Jsoup.parse(renderHtml(String.join("\n",
        "WITH ND-Root DISPLAY Main;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "#TITLE WITH ND-Root DISPLAY Title;",
        "WITH ND-Root DISPLAY Buyer: CGDIS;",
        "")));
    assertEquals("Title", html.title());
    final Element header = html.selectFirst("body > header.notice-header");
    assertTrue(header != null, "No header above the tabs");
    assertEquals("Heading", textOf(header.selectFirst(".heading")));
    assertEquals("Buyer: CGDIS", textOf(header.selectFirst(".lines")));
    assertFalse(textOf(header).contains("Title"));
  }

  @Test
  void testTheFacts_ArePublicationNextToTheHeadingAndWhatIsBoughtUnderIt() throws Exception {
    final Document html = Jsoup.parse(renderHtml(String.join("\n",
        "WITH ND-Root DISPLAY Main;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "#COUNTRY WITH ND-Root DISPLAY Country;",
        "#MAIN-CLASSIFICATION WITH ND-Root DISPLAY Classification;",
        "#MAIN-NATURE WITH ND-Root DISPLAY Main nature: services;",
        "#FORM-TYPE WITH ND-Root DISPLAY Form;",
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: contract notice;",
        "#PUBLICATION-NUMBER WITH ND-Root DISPLAY Number;",
        "#OJ-ISSUE WITH ND-Root DISPLAY Issue;",
        "#PUBLICATION-DATE WITH ND-Root DISPLAY Date;",
        "WITH ND-Root DISPLAY Buyer: CGDIS;",
        "")));
    final Element header = html.selectFirst(".notice-header");
    // The heading, then the OJ S issue and the publication date, then the other lines: the order
    // of a narrow page, where they are one under the other.
    final Element headline = header.selectFirst(".notice-header > .headline");
    assertEquals(List.of("headings", "facts publication", "lines"),
        headline.children().stream().map(Element::className).toList());
    assertEquals("Issue Date", textOf(headline.selectFirst(".facts.publication")));
    // Under them, what is bought, then the notice type, each with its caption for screen readers.
    final Element kind = header.selectFirst(".notice-header > .facts.kind");
    assertEquals("Main nature: services Notice type: contract notice", textOf(kind));
    assertEquals("Main nature", textOf(kind.selectFirst(".main-nature .caption")));
    assertEquals("Notice type", textOf(kind.selectFirst(".notice-type .caption")));
    // The parts that the heading and the subheading already show are not repeated.
    for (final String part : List.of("Classification", "Number", "Country", "Form")) {
      assertFalse(textOf(header).contains(part), part);
    }
  }

  @Test
  void testAHeaderWithUnshownPartsOnly_HasNothingToShow() throws Exception {
    // The page does not show such a header (see style.css): it has no heading, no line and no fact.
    final Document html = Jsoup.parse(renderHtml(String.join("\n",
        "WITH ND-Root DISPLAY Main;",
        "--- HEADER ---",
        "#TITLE WITH ND-Root DISPLAY Title;",
        "#COUNTRY WITH ND-Root DISPLAY Country;",
        "#MAIN-CLASSIFICATION WITH ND-Root DISPLAY Classification;",
        "#FORM-TYPE WITH ND-Root DISPLAY Form;",
        "#PUBLICATION-NUMBER WITH ND-Root DISPLAY Number;",
        "")));
    assertEquals("Title", html.title());
    final Element header = html.selectFirst("body > header.notice-header");
    assertTrue(header != null, "No header above the tabs");
    assertTrue(header.children().isEmpty(), header.outerHtml());
  }

  @Test
  void testTheHeaderInJson_HasItsPartsAndLines() throws Exception {
    final String json = renderJson(String.join("\n",
        "WITH ND-Root DISPLAY Main;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "WITH ND-Root DISPLAY Buyer: CGDIS;",
        ""));
    assertEquals("HEADING", jsonValue(json, "?header?parts?1?part").getStringValue());
    assertEquals("", jsonValue(json, "?header?parts?1?caption").getStringValue());
    assertEquals("Heading", jsonValue(json, "?header?parts?1?value").getStringValue());
    assertEquals("Buyer", jsonValue(json, "?header?lines?1?caption").getStringValue());
    assertEquals("CGDIS", jsonValue(json, "?header?lines?1?value").getStringValue());
  }

  /**
   * @return the text displayed, as a browser shows it: the viewer displays the spaces of free text
   *         as punctuation spaces (U+2008), which are compared here as ordinary spaces
   */
  private static String textOf(final Element element) {
    return element.text().replace(' ', ' ').replace(' ', ' ').replaceAll("\\s+", " ")
        .trim();
  }

  private static XdmItem jsonValue(final String json, final String path) throws SaxonApiException {
    final XPathCompiler compiler = new Processor(false).newXPathCompiler();
    compiler.declareVariable(new QName("json"));
    final XPathSelector selector = compiler.compile("parse-json($json)" + path).load();
    selector.setVariable(new QName("json"), new XdmAtomicValue(json));
    final List<XdmItem> values = new ArrayList<>();
    selector.evaluate().forEach(values::add);
    assertEquals(1, values.size(), "Not one value at " + path);
    return values.get(0);
  }

  private static String renderHtml(final String template)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "header-section-test", template,
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    return render(Files.readString(xsl, NoticeViewerConstants.DEFAULT_CHARSET));
  }

  private static String renderJson(final String template) throws Exception {
    return render(EfxTranslator.translateTemplate(
        new DependencyFactoryForUnitTesting(SDK_ROOT_DIR), SDK_VERSION, "json", template,
        NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS));
  }

  private static String render(final String xsl)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    return NoticeViewer.Builder
        .create()
        .withXsltProfiler(false)
        .withEfxProfiler(false)
        .withUriResolver(new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR))
        .build()
        .generateHtmlString("en", "header-section-test",
            new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)),
            xsl);
  }
}
