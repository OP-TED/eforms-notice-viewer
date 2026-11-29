package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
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
 * Renders EFX 2 templates with bulleted lines, as an HTML page and as JSON, and checks that each
 * bulleted line is a section of its own with the class "bulleted", nested as it is written, as
 * style.css expects.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class BulletedLineTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  // Two bulleted lines under a normal line, the second with a caption and a bulleted line nested
  // in it.
  private static final String TEMPLATE = String.join("\n",
      "WITH ND-Root DISPLAY Roles;",
      "\t* WITH ND-Root DISPLAY Buyer;",
      "\t* WITH ND-Root DISPLAY Phone: 123;",
      "\t\t* WITH ND-Root DISPLAY Nested;",
      "");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testABulletedLine_IsASectionWithTheClassBulleted_NestedAsWritten() throws Exception {
    final Element roles = Jsoup.parse(renderHtml(TEMPLATE)).selectFirst(".body > section");
    assertEquals(List.of("normal", "nesting-1"), styleAndNestingOf(roles));
    final List<Element> items = roles.children().stream()
        .filter(child -> child.tagName().equals("section")).collect(Collectors.toList());
    assertEquals(2, items.size());
    assertEquals(List.of("bulleted", "nesting-2"), styleAndNestingOf(items.get(0)));
    assertEquals("Buyer", textOf(items.get(0)));
    assertEquals(List.of("bulleted", "nesting-2"), styleAndNestingOf(items.get(1)));
    assertEquals("Phone", textOf(items.get(1).selectFirst("> .line-text .caption")));
    assertEquals("123", textOf(items.get(1).selectFirst("> .line-text .content")));
    final Element nested = items.get(1).selectFirst("> section");
    assertEquals(List.of("bulleted", "nesting-3"), styleAndNestingOf(nested));
    assertEquals("Nested", textOf(nested));
    assertTrue(roles.select(".number").isEmpty());
  }

  @Test
  void testABulletedLineOfATemplate_IsBulletedWhereTheTemplateIsInvoked() throws Exception {
    final Element roles = Jsoup.parse(renderHtml(String.join("\n",
        "--- TEMPLATE roles ---",
        "* DISPLAY Buyer;",
        "* DISPLAY Seller;",
        "--- MAIN ---",
        "WITH ND-Root DISPLAY Roles;",
        "\tWITH ND-Root INVOKE roles();",
        ""))).selectFirst(".body > section");
    final List<String> items = roles.select("> section.bulleted").stream()
        .map(BulletedLineTest::textOf).collect(Collectors.toList());
    assertEquals(List.of("Buyer", "Seller"), items);
    assertTrue(roles.select("> section.bulleted").stream()
        .allMatch(item -> item.hasClass("nesting-2")));
  }

  @Test
  void testABulletedLineInJson_IsASectionWithTheClassBulleted() throws Exception {
    final Document body =
        Jsoup.parse(jsonValue(renderJson(TEMPLATE), "?body").getStringValue());
    assertEquals(List.of("Buyer", "Phone: 123 Nested", "Nested"),
        body.select("section.bulleted").stream().map(BulletedLineTest::textOf)
            .collect(Collectors.toList()));
  }

  /** @return the style class and the nesting class of a line, in the order they are written */
  private static List<String> styleAndNestingOf(final Element section) {
    return section.classNames().stream()
        .filter(name -> List.of("heading", "normal", "bulleted").contains(name)
            || name.startsWith("nesting-"))
        .collect(Collectors.toList());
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
        .generateFile(SDK_VERSION, "bulleted-line-test", template,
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
        .generateHtmlString("en", "bulleted-line-test",
            new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)),
            xsl);
  }
}
