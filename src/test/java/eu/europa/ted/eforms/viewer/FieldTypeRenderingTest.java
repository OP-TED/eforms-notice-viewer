package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import eu.europa.ted.eforms.NoticeDocument;
import eu.europa.ted.eforms.viewer.generator.XslGenerator;
import eu.europa.ted.eforms.viewer.util.xml.TranslationUriResolver;

/**
 * Displays values of fields of different eForms types in HTML: an e-mail address is a mailto: link, a
 * web address a link to itself, and an identifier is in a monospace font. Any other value is displayed
 * as it is.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class FieldTypeRenderingTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  // The companies of the notice, ORG-0001 to ORG-0008, have these e-mail addresses
  // (BT-506-Organization-Company), and the first seven these web addresses (BT-505-Organization-Company).
  private static final List<String> EMAILS = List.of("info@fin-adm.com", "info@example.com",
      "info@env-dpt.com", "info@example.com", "info@appeal-adm-proc.com", "info@pub-mediator.com",
      "esender@esendcorp.lu", "service-provider@service-provider-corp.lu");
  private static final List<String> WEB_ADDRESSES = List.of("https://www.fin-adm.com",
      "https://www.fin-leg.com", "https://www.env-dpt.com", "https://www.employment-legis.com",
      "https://www.appeal-adm-proc.com", "https://www.pub-mediator.com", "https://esendercorp.eu");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testEmailAddresses_AreMailtoLinks() throws Exception {
    final Element value = value(render("ND-Root", "${BT-506-Organization-Company}", notice()));
    assertEquals(EMAILS.stream().map(email -> "mailto:" + email).collect(Collectors.toList()), hrefs(value));
    assertEquals(String.join(", ", EMAILS), value.text());
  }

  @Test
  void testTheValueOfAnEmailField_IsAMailtoLink() throws Exception {
    final Element body = render("BT-506-Organization-Company", "$value", notice());
    assertEquals(EMAILS.stream().map(email -> "mailto:" + email).collect(Collectors.toList()), hrefs(body));
  }

  @Test
  void testWebAddresses_LinkToThemselves() throws Exception {
    final Element value = value(render("ND-Root", "${BT-505-Organization-Company}", notice()));
    assertEquals(WEB_ADDRESSES, hrefs(value));
    assertEquals(String.join(", ", WEB_ADDRESSES), value.text());
  }

  @Test
  void testAWebAddressWithoutHttp_IsLinkedWithHttp_AndShownAsItIs() throws Exception {
    final Element value = value(render("ND-Root", "${BT-505-Organization-Company}",
        notice("https://www.fin-leg.com", "www.fin-leg.com")));
    assertEquals("http://www.fin-leg.com", hrefs(value).get(1));
    assertTrue(value.text().contains(", www.fin-leg.com, "), value.text());
  }

  @Test
  void testAWebAddressOfAnotherKind_NeverGivesALinkOfThatKind() throws Exception {
    final Element value = value(render("ND-Root", "${BT-505-Organization-Company}",
        notice("https://www.fin-leg.com", "javascript:alert(1)")));
    assertEquals("http://javascript:alert(1)", hrefs(value).get(1));
  }

  @Test
  void testAnEmailAddressInALinkOfTheTemplate_IsTextInThatLink() throws Exception {
    final Element body = render("BT-506-Organization-Company",
        "$value@{concat('mailto:', BT-506-Organization-Company)}", notice());
    assertEquals(EMAILS.stream().map(email -> "mailto:" + email).collect(Collectors.toList()), hrefs(body));
    assertEquals(0, body.select("a a").size(), body.outerHtml());
  }

  @Test
  void testWebAddressesInALinkOfTheTemplate_AreTextInThatLink() throws Exception {
    final Element body =
        render("ND-Root", "${BT-505-Organization-Company}@{'https://example.com/'}", notice());
    assertEquals(List.of("https://example.com/"), hrefs(body));
    assertEquals(String.join(", ", WEB_ADDRESSES), body.selectFirst("a").text());
  }

  @Test
  void testWebAddressesInANavigationEntry_AreTextInItsLink() throws Exception {
    final Element body = renderViewTemplate(String.join("\n",
        "1 WITH ND-Root DISPLAY Web ${BT-505-Organization-Company};",
        "--- NAVIGATION ---",
        "1 WITH ND-Root DISPLAY Web ${BT-505-Organization-Company};",
        ""), notice());
    final Element navigation = body.selectFirst(".navigation");
    assertEquals(1, navigation.select("a[href^=#]").size(), navigation.outerHtml());
    assertEquals(List.of(), navigation.select("a[href^=http]").eachAttr("href"));
    assertTrue(navigation.selectFirst("a[href^=#]").text().contains("https://www.fin-adm.com"),
        navigation.outerHtml());
    // In the main section, the web addresses are links.
    assertEquals(WEB_ADDRESSES, hrefs(body.selectFirst(".main")));
  }

  @Test
  void testIdentifiers_AreInTheMonospaceFont() throws Exception {
    final Element value = value(render("ND-Root", "${BT-137-Lot}", notice()));
    assertTrue(value.hasClass("identifier"), value.outerHtml());
    assertTrue(value.text().startsWith("LOT-0001, LOT-0002"), value.text());
  }

  @Test
  void testIdentifierReferences_AreInTheMonospaceFont() throws Exception {
    final Element body = render("ND-Root", "${OPT-300-Procedure-Buyer}", notice());
    assertTrue(value(body).hasClass("identifier"), body.outerHtml());
  }

  @Test
  void testATextValue_IsNeitherALinkNorAnIdentifier() throws Exception {
    final Element value = value(render("ND-Root", "${BT-21-Procedure}", notice()));
    assertEquals(List.of(), hrefs(value));
    assertTrue(!value.hasClass("identifier") && !value.text().isEmpty(), value.outerHtml());
  }

  @Test
  void testACalculatedValue_IsDisplayedAsText() throws Exception {
    final Element value = value(render("ND-Root", "${concat('see ', 'www.example.com')}", notice()));
    assertEquals(List.of(), hrefs(value));
    assertEquals("see www.example.com", value.text());
  }

  /** The first value displayed. */
  private static Element value(final Element body) {
    return body.selectFirst(".main .value");
  }

  private static List<String> hrefs(final Element element) {
    return element.select("a[href]").stream().map(a -> a.attr("href")).collect(Collectors.toList());
  }

  private static NoticeDocument notice() throws Exception {
    return new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET));
  }

  /** The test notice with a text of it replaced. */
  private static NoticeDocument notice(final String text, final String replacement) throws Exception {
    final String xml = Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET);
    assertTrue(xml.contains(text), text);
    return new NoticeDocument(xml.replace(text, replacement));
  }

  /** Renders one template line with the given context and template for a notice, and returns the page. */
  private static Element render(final String context, final String template, final NoticeDocument notice)
      throws Exception {
    return renderViewTemplate("WITH " + context + " DISPLAY " + template + ";\n", notice);
  }

  /** Renders a view template for a notice, and returns the page. */
  private static Element renderViewTemplate(final String viewTemplate, final NoticeDocument notice)
      throws Exception {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "field-type-test", viewTemplate,
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
    final String html = NoticeViewer.Builder
        .create()
        .withXsltProfiler(false)
        .withEfxProfiler(false)
        .withUriResolver(new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR))
        .build()
        .generateHtmlString("en", "field-type-test", notice,
            Files.readString(xsl, NoticeViewerConstants.DEFAULT_CHARSET));
    return Jsoup.parse(html).body();
  }
}
