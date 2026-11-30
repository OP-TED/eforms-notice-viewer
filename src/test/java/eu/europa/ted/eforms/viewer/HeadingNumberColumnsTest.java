package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import eu.europa.ted.eforms.NoticeDocument;
import eu.europa.ted.eforms.viewer.generator.XslGenerator;
import eu.europa.ted.eforms.viewer.util.xml.TranslationUriResolver;

/**
 * In HTML, as in the PDF, the numbers of the headings of the main area hang in a column per heading
 * level, as wide as the widest number of that level with two spaces after it: the main area gets the
 * widths as custom properties, which its style sheet uses.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class HeadingNumberColumnsTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testEachHeadingLevel_HasTheColumnOfItsWidestNumber() throws Exception {
    final Element main = main(String.join("\n",
        "1 WITH ND-Root DISPLAY First;",
        "\tWITH ND-Root DISPLAY Line: a;",
        "12 WITH ND-Root DISPLAY Twelfth;",
        "\t1 WITH ND-Root DISPLAY Sub;",
        "\t\tWITH ND-Root DISPLAY Line: b;",
        ""));
    assertTrue(main.hasClass("number-columns"), main.outerHtml());
    // Level 1, "12" and two spaces: (2 × 0.556 + 2 × 0.278) em at 1.75rem, and 0.05rem more.
    // Level 2, "12.1" and two spaces: (3 × 0.556 + 3 × 0.278) em at 1.5rem, and 0.05rem more.
    assertEquals(List.of("--number-column: 2.969rem", "--number-column: 2.969rem", "--number-column: 3.803rem"),
        main.select("section.heading").eachAttr("style"));
  }

  @Test
  void testAHeadingNestedInALine_StartsAtTheLeftEdge() throws Exception {
    final Element main = main(String.join("\n",
        "1 WITH ND-Root DISPLAY First;",
        "\tWITH ND-Root DISPLAY Line;",
        "\t\t1 WITH ND-Root DISPLAY Nested;",
        "\t\t\tWITH ND-Root DISPLAY Line: b;",
        ""));
    // Moved back by the indent of the line it is nested in: the column of heading 1, 1.996rem. Its own
    // number, "1" at level 2: (0.556 + 2 × 0.278) em at 1.5rem, and 0.05rem more.
    assertEquals(List.of("--number-column: 1.996rem", "--number-column: 1.718rem; margin-left: -1.996rem; padding-left: 0"),
        main.select("section.heading").eachAttr("style"));
  }

  @Test
  void testWithoutNumberedHeadings_TheHeadingsHaveAnEmptyColumn() throws Exception {
    final Element main = main("# WITH ND-Root DISPLAY Heading without number;\n\tWITH ND-Root DISPLAY Line: a;\n");
    assertEquals(List.of("--number-column: 0rem"), main.select("section.heading").eachAttr("style"));
  }

  @Test
  void testAnEmptyMainSection_IsDisplayed() throws Exception {
    final Element main = main(String.join("\n",
        "--- HEADER ---",
        "#TITLE WITH ND-Root DISPLAY Title of the notice;",
        ""));
    assertEquals(List.of(), main.select("section"));
  }

  private static Element main(final String viewTemplate) throws Exception {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "number-columns-test", viewTemplate,
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final String html = NoticeViewer.Builder
        .create()
        .withXsltProfiler(false)
        .withEfxProfiler(false)
        .withUriResolver(new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR))
        .build()
        .generateHtmlString("en", "number-columns-test",
            new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)),
            Files.readString(xsl, NoticeViewerConstants.DEFAULT_CHARSET));
    return Jsoup.parse(html).body().selectFirst(".main");
  }
}
