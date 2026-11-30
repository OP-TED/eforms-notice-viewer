package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * Renders EFX 2 templates whose variables have the names of the sections of the page, as an HTML
 * page and as JSON, and checks that the lines of every section see these variables: the variables
 * that the viewer declares for itself never hide them.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class ViewTemplateVariableTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  private static final List<String> NAMES =
      List.of("header", "body", "summary-lines", "summary", "navigation");

  /**
   * A view template that declares a variable for each name, and displays "Shown" in a line of each
   * section only when the line sees all of them.
   */
  private static final String TEMPLATE = String.join("\n",
      declarations(),
      "WITH ND-Root" + allSeen() + " DISPLAY Shown;",
      "--- HEADER ---",
      "#HEADING WITH ND-Root" + allSeen() + " DISPLAY Shown;",
      "--- SUMMARY ---",
      "WITH ND-Root" + allSeen() + " DISPLAY Shown;",
      "--- NAVIGATION ---",
      "WITH ND-Root" + allSeen() + " DISPLAY Shown;",
      "");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testInHtml_EverySection_SeesTheVariables() throws Exception {
    final Document html = Jsoup.parse(renderHtml(TEMPLATE));
    assertEquals("Shown", html.selectFirst(".body").text());
    assertEquals("Shown", html.selectFirst("header.notice-header .heading").text());
    assertEquals("Shown", html.selectFirst(".summary-content").text());
    assertEquals("Shown", html.selectFirst(".nav-content").text());
  }

  @Test
  void testInJson_EverySection_SeesTheVariables() throws Exception {
    final String json = renderJson(TEMPLATE);
    assertEquals("Shown", Jsoup.parse(jsonValue(json, "?body").getStringValue()).text());
    assertEquals("Shown", jsonValue(json, "?header?parts?1?value").getStringValue());
    assertEquals("Shown", Jsoup.parse(jsonValue(json, "?summary").getStringValue()).text());
    assertEquals("Shown", jsonValue(json, "?navigation?1?label").getStringValue());
  }

  /** @return a declaration of each variable, all with the value 'Expected' */
  private static String declarations() {
    final List<String> lines = new ArrayList<>();
    NAMES.forEach(name -> lines.add("LET text:$" + name + " = 'Expected';"));
    return String.join("\n", lines);
  }

  /** @return a predicate that is true only when every variable has the value 'Expected' */
  private static String allSeen() {
    final List<String> conditions = new ArrayList<>();
    NAMES.forEach(name -> conditions.add("$" + name + " == 'Expected'"));
    return "[" + String.join(" and ", conditions) + "]";
  }

  private static XdmItem jsonValue(final String json, final String path) throws SaxonApiException {
    final XPathCompiler compiler = new Processor(false).newXPathCompiler();
    compiler.declareVariable(new QName("json"));
    final XPathSelector selector = compiler.compile("parse-json($json)" + path).load();
    selector.setVariable(new QName("json"), new XdmAtomicValue(json));
    final List<XdmItem> values = new ArrayList<>();
    selector.evaluate().forEach(values::add);
    assertTrue(values.size() == 1, "Not one value at " + path + ": " + values.size());
    return values.get(0);
  }

  private static String renderHtml(final String template)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "view-template-variable-test", template,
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
        .generateHtmlString("en", "view-template-variable-test",
            new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)),
            xsl);
  }
}
