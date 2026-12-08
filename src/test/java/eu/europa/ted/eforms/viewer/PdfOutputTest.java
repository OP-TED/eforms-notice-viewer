package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.transform.URIResolver;
import javax.xml.transform.dom.DOMSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.verapdf.gf.foundry.VeraGreenfieldFoundryProvider;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.verapdf.pdfa.Foundries;
import org.verapdf.pdfa.PDFAParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import eu.europa.ted.eforms.NoticeDocument;
import eu.europa.ted.eforms.viewer.generator.PdfGenerator;
import eu.europa.ted.eforms.viewer.generator.PdfLayoutException;
import eu.europa.ted.eforms.viewer.generator.XslGenerator;
import eu.europa.ted.eforms.viewer.util.xml.TranslationUriResolver;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.XPathCompiler;
import net.sf.saxon.s9api.XdmNode;

/**
 * Prints EFX 2 templates as PDF for a notice, and checks what the PDF shows (with the text that
 * PDFBox extracts), its bookmarks, its conformance to PDF/A (with veraPDF, a validator independent
 * of FOP), and the layout decisions that are visible in the XSL-FO.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class PdfOutputTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");
  private static final Path SDK1_NOTICE =
      Path.of("src", "test", "resources", "xml", "1.0", "16_cn_24_maximal-test.xml");

  /** The labels that the PDF adds to those of the SDK: the titles of two parts, the TED link. */
  private static final Map<String, String> PDF_LABELS = Map.of(
      "auxiliary|text|summary", "Summary",
      "auxiliary|text|table-of-contents", "Table of contents",
      "auxiliary|text|notice-on-ted", "See the notice on TED website");

  /** The left margin of the pages, 18mm, in points. */
  private static final float MARGIN = 18 / 25.4f * 72;

  /** The page of the notice on the TED website: its publication number is 00000318-2022. */
  private static final String TED_PAGE = "https://ted.europa.eu/en/notice/-/detail/318-2022";

  /** A notice with every section: header, summary, navigation and main section. */
  private static final String TEMPLATE = String.join("\n",
      "#notice-info WITH ND-Root DISPLAY Notice information;",
      "\tWITH ND-Root DISPLAY Main line: CGDIS;",
      "1 WITH ND-Lot DISPLAY Lot ${BT-137-Lot};",
      "\t1 WITH BT-21-Lot DISPLAY Title ${BT-137-Lot};",
      "\t\tWITH BT-21-Lot DISPLAY Lot title: ${BT-21-Lot};",
      "--- NAVIGATION ---",
      "#notice-info WITH ND-Root DISPLAY Notice information;",
      "1 WITH ND-Lot DISPLAY Lot ${BT-137-Lot};",
      "\t1 WITH BT-21-Lot DISPLAY Title ${BT-137-Lot};",
      "--- SUMMARY ---",
      "WITH ND-Root DISPLAY Summary line: first;",
      "--- HEADER ---",
      "#HEADING WITH ND-Root DISPLAY Heading of the notice;",
      "#TITLE WITH ND-Root DISPLAY Title of the notice;",
      "#COUNTRY WITH ND-Root DISPLAY Country: Narnia;",
      "#MAIN-CLASSIFICATION WITH ND-Root DISPLAY Main classification: 66510000;",
      "#MAIN-NATURE WITH ND-Root DISPLAY Main nature: services;",
      "#FORM-TYPE WITH ND-Root DISPLAY Form type: Narnian competition;",
      "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: Contract notice;",
      "#PUBLICATION-NUMBER WITH ND-Root DISPLAY 00123456-2026;",
      "#OJ-ISSUE WITH ND-Root DISPLAY OJ S issue number: 123/2026;",
      "#PUBLICATION-DATE WITH ND-Root DISPLAY 12/11/2026;",
      "");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  @Test
  void testThePdf_ConformsToPdfA() throws Exception {
    VeraGreenfieldFoundryProvider.initialise();
    // With all the labels, so that the part titles and the TED link are checked too. The headings
    // "Lot ${BT-137-Lot}" print identifiers, so the monospace font is checked too.
    final byte[] pdf = viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE));
    try (PDFAParser parser =
        Foundries.defaultInstance().createParser(new ByteArrayInputStream(pdf))) {
      final PDFAValidator validator =
          Foundries.defaultInstance().createValidator(parser.getFlavour(), false);
      final ValidationResult result = validator.validate(parser);
      final List<String> failures = new ArrayList<>();
      result.getTestAssertions().stream()
          .filter(assertion -> assertion.getStatus() != TestAssertion.Status.PASSED)
          .forEach(assertion -> failures.add(assertion.getRuleId() + " " + assertion.getMessage()));
      assertEquals("2a", parser.getFlavour().getId());
      assertTrue(result.isCompliant(), "Not PDF/A: " + failures);
    }
  }

  @Test
  void testThePdf_ShowsTheTitleBlockTheSummaryTheTableOfContentsThenTheNotice() throws Exception {
    final String text = textOf(pdf(TEMPLATE));
    final int heading = text.indexOf("Heading of the notice");
    final int summary = text.indexOf("Summary line");
    final int toc = text.indexOf("Notice information");
    final int notice = text.indexOf("Main line");
    assertTrue(heading >= 0 && heading < summary && summary < toc && toc < notice, text);
    // The table of contents and the notice both show the heading.
    assertTrue(text.indexOf("Notice information", toc + 1) > toc);
  }

  @Test
  void testTheTableOfContentsAndTheNotice_EachStartOnANewPage() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)))) {
      assertEquals(1, pageWith(pdf, "Summary line"));
      assertEquals(2, pageWith(pdf, "Table of contents"));
      final int notice = pageWith(pdf, "Main line");
      assertTrue(notice > 2);
      // The notice starts at the top of its page, with its first heading.
      assertTrue(textOfPage(pdf, notice).startsWith("Notice information"), textOfPage(pdf, notice));
    }
    // Without the summary, the table of contents follows the title block on the first page.
    try (PDDocument pdf = Loader.loadPDF(viewer(false, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)))) {
      assertEquals(1, pageWith(pdf, "Heading of the notice"));
      assertEquals(1, pageWith(pdf, "Table of contents"));
      assertTrue(pageWith(pdf, "Main line") > 1);
    }
  }

  @Test
  void testWithoutNotice_ThereIsNoEmptyPageAtTheEnd() throws Exception {
    // The main section displays nothing for this notice, which has no modification.
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "WITH ND-Modification DISPLAY Modification: here;",
        "--- SUMMARY ---",
        "WITH ND-Root DISPLAY Summary line: first;",
        "")))) {
      assertEquals(1, pdf.getNumberOfPages());
    }
  }

  @Test
  void testThePartTitles_AreTheirLabels() throws Exception {
    final String text = textOf(viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)));
    assertTrue(text.indexOf("Summary\n") >= 0, text);
    assertTrue(text.indexOf("Summary\n") < text.indexOf("Summary line"), text);
    assertTrue(text.contains("Table of contents"), text);
  }

  @Test
  void testAPartWithoutLabel_HasNoTitle() throws Exception {
    final String text = textOf(viewer(true, true, labels(false))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)));
    assertFalse(text.contains("Table of contents"), text);
    assertFalse(text.contains("Summary\n"), text);
    assertFalse(text.contains("auxiliary|text|"), text);
  }

  @Test
  void testAPublishedNotice_LinksToItsPageOnTheTedWebsite_BelowTheTitleBlock() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)))) {
      assertEquals(List.of(TED_PAGE), links(pdf, 1));
      final String page = textOfPage(pdf, 1);
      final int link = page.indexOf("See the notice on TED website");
      assertTrue(link > page.indexOf("12/11/2026") && link < page.indexOf("Summary\n"), page);
    }
    // The address is that of the page in the display language.
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(true))
        .generatePdfBytes("fr", "pdf-test", notice(), xsl(TEMPLATE)))) {
      assertEquals(List.of(TED_PAGE.replace("/en/", "/fr/")), links(pdf, 1));
    }
  }

  @Test
  void testWithoutItsLabel_ThereIsNoTedLink() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(TEMPLATE))) {
      assertEquals(List.of(), links(pdf, 1));
    }
  }

  @Test
  void testANoticeNotPublished_HasNoTedLink() throws Exception {
    final String published =
        "<efbc:NoticePublicationID schemeName=\"ojs-notice-id\">00000318-2022</efbc:NoticePublicationID>";
    final String xml = Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET);
    assertTrue(xml.contains(published));
    final NoticeDocument notice = new NoticeDocument(xml.replace(published, ""));
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice, xsl(TEMPLATE)))) {
      assertEquals(List.of(), links(pdf, 1));
      assertFalse(textOfPage(pdf, 1).contains("See the notice on TED website"));
    }
  }

  @Test
  void testTheSummaryAndTheTableOfContents_CanBeLeftOut() throws Exception {
    final String text = textOf(viewer(false, false).generatePdfBytes("en", "pdf-test", notice(),
        xsl(TEMPLATE)));
    assertFalse(text.contains("Summary line"), text);
    assertEquals(text.indexOf("Notice information"), text.lastIndexOf("Notice information"), text);
    assertTrue(text.contains("Main line"), text);
  }

  @Test
  void testAPublicationFact_ShowsItsCaptionAboveItsValue() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(TEMPLATE))) {
      final String page = textOfPage(pdf, 1);
      final int caption = page.indexOf("OJ S issue number");
      assertTrue(caption >= 0, page);
      assertTrue(page.indexOf("123/2026") > caption, page);
      // A fact without caption shows its value only.
      assertTrue(page.contains("12/11/2026"), page);
    }
  }

  @Test
  void testThePublicationFacts_AreNextToTheHeading() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, TEMPLATE);
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    final String row = "//fo:block[@background-color]//fo:table-row";
    assertEquals("true", xpath.evaluate(
        "contains(string((" + row + "/fo:table-cell)[1]), 'Heading of the notice')", fo).toString());
    assertEquals("true", xpath.evaluate(
        "contains(string((" + row + "/fo:table-cell)[2]), '123/2026')", fo).toString());
    assertEquals("true", xpath.evaluate(
        "contains(string((" + row + "/fo:table-cell)[2]), '12/11/2026')", fo).toString());
  }

  @Test
  void testATitleBlockWithAHeadingButNoPublicationFacts_HasNoTable_AndSetsTheNoticeTypeApart()
      throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, String.join("\n",
        "WITH ND-Root DISPLAY Main line: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: Contract notice;",
        ""));
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    final String band = "//fo:block[@background-color]";
    assertEquals("0", xpath.evaluate("count(" + band + "//fo:table)", fo).toString());
    assertEquals("true", xpath.evaluate(
        "contains(string(" + band + "//fo:block[@space-before = '18pt']), 'Contract notice')", fo)
        .toString());
  }

  @Test
  void testATitleBlockWithoutHeading_LeavesTheFirstHeadingOfTheNoticeAtLevel1() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Line: value;",
        "--- HEADER ---",
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: Contract notice;",
        ""));
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    assertEquals("1", xpath.evaluate("count(//fo:block[@background-color])", fo).toString());
    assertEquals("H1", xpath.evaluate("string((//fo:flow//fo:block[starts-with(@role, 'H')])[1]/@role)", fo)
        .toString());
  }

  @Test
  void testATitleBlockWithoutPublicationFacts_HasNoTableNorSpaceAboveTheNoticeType()
      throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, String.join("\n",
        "WITH ND-Root DISPLAY Main line: value;",
        "--- HEADER ---",
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: Contract notice;",
        ""));
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    final String band = "//fo:block[@background-color]";
    assertEquals("1", xpath.evaluate("count(" + band + ")", fo).toString());
    assertEquals("0", xpath.evaluate("count(" + band + "//fo:table)", fo).toString());
    assertEquals("0", xpath.evaluate("count(" + band + "//fo:block[@space-before = '18pt'])", fo)
        .toString());
  }

  @Test
  void testThePublicationNumber_IsInTheFooterNotInTheTitleBlock() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, TEMPLATE);
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    assertEquals("false", xpath.evaluate(
        "contains(string(//fo:flow//fo:block[@background-color]), '00123456-2026')", fo).toString());
    assertEquals("true", xpath.evaluate(
        "contains(string(//fo:static-content[@flow-name = 'footer']), '00123456-2026')", fo).toString());
  }

  @Test
  void testAHeaderWithUnprintedPartsOnly_HasNoTitleBlock() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Line: value;",
        "--- HEADER ---",
        "#COUNTRY WITH ND-Root DISPLAY Country: Narnia;",
        "#MAIN-CLASSIFICATION WITH ND-Root DISPLAY Main classification: some;",
        "#FORM-TYPE WITH ND-Root DISPLAY Form type: competition;",
        // A printed part, but a caption with an empty value: the notice has no change, so no BT-758.
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: ${BT-758-notice};",
        "#PUBLICATION-NUMBER WITH ND-Root DISPLAY Publication number: 00123456-2026;",
        ""));
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    // No grey band, and the first heading of the notice is the heading of level 1 of the document.
    assertEquals("0", xpath.evaluate("count(//fo:block[@background-color])", fo).toString());
    assertEquals("H1", xpath.evaluate("string((//fo:flow//fo:block[starts-with(@role, 'H')])[1]/@role)", fo)
        .toString());
  }

  @Test
  void testAFactWithoutValue_IsLeftOut() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "WITH ND-Root DISPLAY Main line: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        // Captions with empty values, one for each lot (the notice has no change, so no BT-758).
        "#MAIN-NATURE WITH ND-Root DISPLAY Main nature: services;",
        "#NOTICE-TYPE WITH ND-Lot DISPLAY Notice type: ${BT-758-notice};",
        "")))) {
      final String page = textOfPage(pdf, 1);
      assertTrue(page.contains("SERVICES"), page);
      assertFalse(page.contains(","), page);
      assertFalse(page.toUpperCase().contains("NOTICE TYPE"), page);
    }
  }

  @Test
  void testTheMainNatureAndTheNoticeType_ShowTheirValuesOnly_AndNoCountryNorFormType()
      throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(TEMPLATE))) {
      final String page = textOfPage(pdf, 1);
      // The main nature, then the notice type under it, their values only.
      assertTrue(page.contains("SERVICES"), page);
      assertTrue(page.indexOf("Contract notice") > page.indexOf("SERVICES"), page);
      assertFalse(page.contains("Main nature"), page);
      assertFalse(page.contains("Notice type"), page);
      // The country, the form type and the main classification are not printed: the heading and
      // the subheading of a notice already show them.
      assertFalse(page.toUpperCase().contains("NARNIA"), page);
      assertFalse(page.contains("66510000"), page);
    }
  }

  @Test
  void testFactsOfTheWidestLetters_DoNotFailThePdf() throws Exception {
    // W and the em dash are among the widest characters: a caption and a value made of them are
    // wider than their estimate from the number of characters, and must still fit in the column
    // of the publication facts, the narrowest of the title block (or wrap).
    final String text = textOf(pdf(String.join("\n",
        "WITH ND-Root DISPLAY Main line: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "#MAIN-NATURE WITH ND-Root DISPLAY Main nature: services;",
        "#NOTICE-TYPE WITH ND-Root DISPLAY Notice type: Contract notice;",
        "#PUBLICATION-NUMBER WITH ND-Root DISPLAY Notice publication number: 00786631-2026;",
        "#OJ-ISSUE WITH ND-Root DISPLAY " + "W".repeat(40) + ": " + "W".repeat(12) + ";",
        "#PUBLICATION-DATE WITH ND-Root DISPLAY " + "\u2014".repeat(20) + ": " + "\u2014".repeat(8) + ";",
        "")));
    assertTrue(text.replace("\u200B", "").contains("W".repeat(12)), text);
    assertTrue(text.contains("\u2014".repeat(8)), text);
  }

  @Test
  void testAWordWiderThanItsColumn_IsBrokenAndPrintedInFull() throws Exception {
    // A word of the widest characters in a publication fact of the title block, and a long word in
    // a caption nested six levels deep, where the caption column is narrowest: both are wider than
    // their column even when broken every 12 characters, so the notice is laid out again with words
    // breakable anywhere.
    final String wide = "\u01C4".repeat(14);
    final String text = textOf(pdf(String.join("\n",
        "WITH ND-Root DISPLAY Line;",
        "\tWITH ND-Root DISPLAY Line;",
        "\t\tWITH ND-Root DISPLAY Line;",
        "\t\t\tWITH ND-Root DISPLAY Line;",
        "\t\t\t\tWITH ND-Root DISPLAY Line;",
        "\t\t\t\t\tWITH ND-Root DISPLAY Line;",
        "\t\t\t\t\t\tWITH ND-Root DISPLAY Auftragsbekanntmachungsnummer: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY Heading;",
        "#OJ-ISSUE WITH ND-Root DISPLAY Issue: " + wide + ";",
        "")));
    // The words are broken across lines, but printed in full.
    final String joined = text.replaceAll("\\s", "");
    assertTrue(joined.contains(wide), text);
    assertTrue(joined.contains("Auftragsbekanntmachungsnummer"), text);
  }

  @Test
  void testTheTitle_IsADocumentPropertyOnly() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(TEMPLATE))) {
      assertEquals("Title of the notice", pdf.getDocumentInformation().getTitle());
      assertFalse(new PDFTextStripper().getText(pdf).contains("Title of the notice"));
    }
  }

  @Test
  void testTheFooter_ShowsTheHeaderValuesAsTheyAre_AndThePages() throws Exception {
    final byte[] pdf = pdf(TEMPLATE);
    final String text = textOf(pdf);
    // The values, without their captions.
    assertTrue(text.contains("00123456-2026 · 123/2026"), text);
    // Every page shows its number out of the number of pages.
    final int pages;
    try (PDDocument document = Loader.loadPDF(pdf)) {
      pages = document.getNumberOfPages();
    }
    for (int page = 1; page <= pages; page++) {
      assertTrue(text.contains(page + " / " + pages), text);
    }
  }

  @Test
  void testTheBookmarks_AreTheEntriesOfTheNavigationSection() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(TEMPLATE))) {
      final List<String> titles = new ArrayList<>();
      collectTitles(pdf.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertTrue(titles.contains("Notice information"), titles.toString());
      assertTrue(titles.stream().anyMatch(t -> t.startsWith("1 Lot ")), titles.toString());
      // The titles of the lots are under their lot.
      assertTrue(titles.stream().anyMatch(t -> t.startsWith("> Title ")), titles.toString());
    }
  }

  @Test
  void testTheSummaryAndTheTableOfContents_AreTheFirstBookmarks() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(true))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)))) {
      final List<String> titles = new ArrayList<>();
      collectTitles(pdf.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertEquals(List.of("Summary", "Table of contents", "Notice information"),
          titles.subList(0, 3));
    }
    // Without their labels, they have no bookmark.
    try (PDDocument pdf = Loader.loadPDF(viewer(true, true, labels(false))
        .generatePdfBytes("en", "pdf-test", notice(), xsl(TEMPLATE)))) {
      final List<String> titles = new ArrayList<>();
      collectTitles(pdf.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertEquals("Notice information", titles.get(0));
    }
  }

  @Test
  void testWithoutNavigationSection_TheBookmarksAreTheHeadings() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\t1 WITH ND-Root DISPLAY Purpose;",
        "\t\tWITH ND-Root DISPLAY Line: value;",
        "")))) {
      final List<String> titles = new ArrayList<>();
      collectTitles(pdf.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertEquals(List.of("1 Procedure", "> 1.1 Purpose"), titles);
    }
  }

  @Test
  void testAnEmptyNavigationSection_GivesNoBookmarksAndNoTableOfContents() throws Exception {
    // The navigation section displays nothing for this notice, which has no modification.
    final byte[] pdf = pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Line: value;",
        "--- NAVIGATION ---",
        "1 WITH ND-Modification DISPLAY Modification;",
        ""));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      final List<String> titles = new ArrayList<>();
      collectTitles(document.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertEquals(List.of(), titles);
    }
    final String text = textOf(pdf);
    assertEquals(text.indexOf("Procedure"), text.lastIndexOf("Procedure"), text);
  }

  @Test
  void testALineBreak_IsASpaceInTheBookmarks() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY First\\nSecond;",
        "\tWITH ND-Root DISPLAY Line: value;",
        "")))) {
      final List<String> titles = new ArrayList<>();
      collectTitles(pdf.getDocumentCatalog().getDocumentOutline(), "", titles);
      assertEquals(List.of("1 First Second"), titles);
    }
  }

  @Test
  void testACaptionWithAnEmptyValue_IsPrinted() throws Exception {
    final String text = textOf(pdf(String.join("\n",
        "WITH ND-Root DISPLAY Important caption: ;",
        "WITH ND-Root DISPLAY Next line: value;",
        "")));
    assertTrue(text.contains("Important caption"), text);
    assertTrue(text.contains("Next line"), text);
  }

  @Test
  void testTheRunningHeader_RepeatsUpTo90CharactersOfTheHeading() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Line: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY " + "Word ".repeat(30) + ";",
        "")))) {
      // The table of contents is on page 1, the notice on page 2, under the running header.
      final String page = pageWithRunningHeader(pdf, 2).replaceAll("\\s", "");
      assertTrue(page.startsWith("Word".repeat(18) + "…1Procedure"), page);
    }
  }

  @Test
  void testALongRunningHeader_IsShortenedMore_SoThatItNeverStopsThePdf() throws Exception {
    // The widest character of the fonts, in DejaVu Sans, in words too long for any line.
    final String word = "‱".repeat(100);
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY " + word + ";",
        "\tWITH ND-Root DISPLAY Line: value;",
        "--- HEADER ---",
        "#HEADING WITH ND-Root DISPLAY " + word + ";",
        "")))) {
      final String page = pageWithRunningHeader(pdf, 2).replaceAll("\\s", "");
      // The running header has 34 characters of the heading and 22 of the section, ellipses included.
      assertTrue(page.startsWith("‱".repeat(33) + "…" + "1" + "‱".repeat(19) + "…"), page);
      // The page shows the heading of the section in full.
      assertTrue(page.contains("1" + word + "Line"), page);
    }
  }

  @Test
  void testAWord_CanBeBrokenBetweenItsLettersOnly() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor,
        "WITH ND-Root DISPLAY Name: registration registrations information;\n");
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    // A word of 12 letters has no break point at its end, where a broken line would start with a
    // space; a word of 13 letters has one before its last letter.
    assertEquals("registration registration\u200Bs information", xpath.evaluate(
        "string((//fo:flow//fo:block[contains(., 'information')])[last()])", fo).toString());
  }

  @Test
  void testALongWord_IsBrokenAndPrintedInFull() throws Exception {
    final String word = "https://example.com/" + "abcdefghij".repeat(40);
    // A colon that is text is written "\:" in a template line.
    final String text =
        textOf(pdf("WITH ND-Root DISPLAY Address: " + word.replace(":", "\\:") + ";\n"));
    assertTrue(text.replaceAll("[\\s​]", "").contains(word), text);
  }

  @Test
  void testEmailAddresses_AreMailtoLinks() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(onePage("WITH ND-Root DISPLAY ${BT-506-Organization-Company};\n", notice()))) {
      assertEquals(List.of("mailto:info@fin-adm.com", "mailto:info@example.com", "mailto:info@env-dpt.com",
          "mailto:info@example.com", "mailto:info@appeal-adm-proc.com", "mailto:info@pub-mediator.com",
          "mailto:esender@esendcorp.lu", "mailto:service-provider@service-provider-corp.lu"), linkTargets(pdf, 1));
      assertTrue(textOfPage(pdf, 1).contains("info@fin-adm.com, info@example.com"), textOfPage(pdf, 1));
    }
  }

  @Test
  void testWebAddresses_LinkToThemselves_WithHttpWhenTheyHaveNone() throws Exception {
    final String xml = Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET);
    assertTrue(xml.contains("https://www.fin-leg.com") && xml.contains("https://www.env-dpt.com"));
    final NoticeDocument notice = new NoticeDocument(xml
        .replace("https://www.fin-leg.com", "www.fin-leg.com")
        .replace("https://www.env-dpt.com", "javascript:alert(1)"));
    try (PDDocument pdf = Loader.loadPDF(onePage("WITH ND-Root DISPLAY ${BT-505-Organization-Company};\n", notice))) {
      assertEquals(List.of("https://www.fin-adm.com", "http://www.fin-leg.com", "http://javascript:alert(1)",
          "https://www.employment-legis.com", "https://www.appeal-adm-proc.com", "https://www.pub-mediator.com",
          "https://esendercorp.eu"), linkTargets(pdf, 1));
      assertTrue(textOfPage(pdf, 1).contains("https://www.fin-adm.com, www.fin-leg.com"), textOfPage(pdf, 1));
    }
  }

  @Test
  void testWebAddressesInALinkOfTheTemplate_AreTextInThatLink() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(onePage(
        "WITH ND-Root DISPLAY ${BT-505-Organization-Company}@{'https://example.com/'};\n", notice()))) {
      assertEquals(List.of("https://example.com/"), linkTargets(pdf, 1));
      assertTrue(textOfPage(pdf, 1).contains("https://www.fin-adm.com, https://www.fin-leg.com"), textOfPage(pdf, 1));
    }
  }

  @Test
  void testAnApostropheInAWebAddress_IsKeptInItsLink() throws Exception {
    final String xml = Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET);
    final NoticeDocument notice =
        new NoticeDocument(xml.replace("https://www.fin-leg.com", "https://www.fin-leg.com/o'brien"));
    try (PDDocument pdf = Loader.loadPDF(onePage("WITH ND-Root DISPLAY ${BT-505-Organization-Company};\n", notice))) {
      assertEquals("https://www.fin-leg.com/o%27brien", linkTargets(pdf, 1).get(1));
    }
  }

  @Test
  void testIdentifiers_ArePrintedInLiberationMono_AndOtherTextInLiberationSans() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(onePage(
        "WITH ND-Root DISPLAY Lots: ${BT-137-Lot};\n1 WITH ND-Lot DISPLAY Lot ${BT-137-Lot};\n", notice()))) {
      // The regular fonts are named LiberationMono and LiberationSans, after a prefix of the subset.
      assertTrue(fontOf(pdf, "LOT-0001").endsWith("+LiberationMono"), fontOf(pdf, "LOT-0001"));
      assertTrue(fontOf(pdf, "Lots").endsWith("+LiberationSans"), fontOf(pdf, "Lots"));
      // In a heading, an identifier is bold, as the rest of the heading.
      assertTrue(fontOf(pdf, "Lot LOT").endsWith("+LiberationSans-Bold"), fontOf(pdf, "Lot LOT"));
      assertTrue(fontOfLast(pdf, "LOT-0001").endsWith("+LiberationMono-Bold"), fontOfLast(pdf, "LOT-0001"));
    }
  }

  @Test
  void testATitleOnlyHeader_IsPrintedWithoutTitleBlock() throws Exception {
    final byte[] pdf = pdf(String.join("\n",
        "WITH ND-Root DISPLAY Main line: value;",
        "--- HEADER ---",
        "#TITLE WITH ND-Root DISPLAY Only a title;",
        ""));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      assertEquals("Only a title", document.getDocumentInformation().getTitle());
    }
    assertTrue(textOf(pdf).contains("Main line"));
  }

  @Test
  void testAHeadingNeverEndsAPage_AndNothingElseIsKeptTogether() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, TEMPLATE);
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    // Each heading (a block with a role H1 to H6, in the flow) stays with what follows it.
    assertEquals("true", xpath.evaluate(
        "every $h in //fo:flow//fo:block[starts-with(@role, 'H')]"
            + " satisfies $h/@keep-with-next.within-page = 'always'", fo).toString());
    assertEquals("0", xpath.evaluate(
        "count(//@*[starts-with(name(), 'keep-together')])"
            + " + count(//fo:flow//*[@keep-with-next.within-page][not(starts-with(@role, 'H'))]"
            + "[not(self::fo:list-block and .//fo:block[starts-with(@role, 'H')])])",
        fo).toString());
  }

  @Test
  void testEveryHeading_StartsAtTheLeftEdge_AndItsLinesAfterItsNumber() throws Exception {
    final Processor processor = new Processor(false);
    final XdmNode fo = fo(processor, String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\t1 WITH ND-Root DISPLAY Purpose;",
        "\t\tWITH ND-Root DISPLAY Line: value;",
        "\t\t* WITH ND-Root DISPLAY Bullet;",
        "\t\t\t1 WITH ND-Root DISPLAY Under a bullet;",
        "\t\t\t\tWITH ND-Root DISPLAY Line: value;",
        ""));
    final XPathCompiler xpath = processor.newXPathCompiler();
    xpath.declareNamespace("fo", "http://www.w3.org/1999/XSL/Format");
    // Every heading of the notice, also one under a bullet, is set at the left edge, its number in a column.
    assertEquals("true", xpath.evaluate(
        "every $h in //fo:flow//fo:block[starts-with(@role, 'H')]"
            + " satisfies $h/ancestor::fo:list-block[1]/@start-indent = '0pt'", fo).toString());
    // The lines under the headings of level 2 (18pt) start after the column of their numbers, as wide as "1.1" and two
    // spaces, (2 × 0.556 + 3 × 0.278) × 18pt, and one point more.
    assertEquals("36.03pt", xpath.evaluate(
        "string((//fo:block[starts-with(@role, 'H')][contains(., 'Purpose')]"
            + "/ancestor::fo:list-block[1]/following-sibling::fo:block)[1]/@start-indent)", fo).toString());
  }

  @Test
  void testTheContentsOfCaptions_AreInOneColumn_UnderHeadingsAndBullets() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Line: alpha;",
        "\t* WITH ND-Root DISPLAY Bullet;",
        "\t\tWITH ND-Root DISPLAY Line: bravo;",
        "\t\t* WITH ND-Root DISPLAY Inner bullet;",
        "\t\t\tWITH ND-Root DISPLAY Line: charlie;",
        "\tWITH ND-Root DISPLAY Outer;",
        "\t\tWITH ND-Root DISPLAY Line: delta;",
        "\t\t* WITH ND-Root DISPLAY Bullet under a line;",
        "\t\t\tWITH ND-Root DISPLAY Line: echo;",
        "")))) {
      // 200pt from the left edge of the text, which is 18mm from the left edge of the page.
      for (String value : List.of("alpha", "bravo", "charlie", "delta", "echo")) {
        assertEquals(MARGIN + 200, xOf(pdf, value), 0.1, value);
      }
    }
  }

  @Test
  void testTheLinesUnderAHeading_StartWhereItsTextStarts_HoweverDeepItIs() throws Exception {
    try (PDDocument pdf = Loader.loadPDF(pdf(String.join("\n",
        "1 WITH ND-Root DISPLAY Procedure;",
        "\tWITH ND-Root DISPLAY Outer;",
        "\t\tWITH ND-Root DISPLAY Inner;",
        "\t\t\t1 WITH ND-Root DISPLAY Deep heading;",
        "\t\t\t\tWITH ND-Root DISPLAY Under the deep heading;",
        "\t\t\t\tWITH ND-Root DISPLAY Caption under it: foxtrot;",
        "")))) {
      assertEquals(xOf(pdf, "Deep"), xOf(pdf, "Under"), 0.1);
      assertEquals(xOf(pdf, "Deep"), xOf(pdf, "Caption"), 0.1);
    }
  }

  @Test
  void testWhatDoesNotFitOnThePage_FailsThePdf() {
    // A stylesheet that writes a line that cannot be broken and is wider than the page.
    final String xsl = "<xsl:stylesheet version=\"3.0\""
        + " xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\""
        + " xmlns:fo=\"http://www.w3.org/1999/XSL/Format\"><xsl:param name=\"LANGUAGE\"/>"
        + "<xsl:template match=\"/\"><fo:root font-family=\"Liberation Sans\">"
        + "<fo:layout-master-set><fo:simple-page-master master-name=\"p\" page-height=\"297mm\""
        + " page-width=\"210mm\"><fo:region-body/></fo:simple-page-master></fo:layout-master-set>"
        + "<fo:page-sequence master-reference=\"p\"><fo:flow flow-name=\"xsl-region-body\">"
        + "<fo:block wrap-option=\"no-wrap\">" + "Unbreakable ".repeat(60) + "</fo:block>"
        + "</fo:flow></fo:page-sequence></fo:root></xsl:template></xsl:stylesheet>";
    final PdfLayoutException exception = assertThrows(PdfLayoutException.class,
        () -> PdfGenerator.Builder.create().build().generateBytes("en", "overflow", "<root/>",
            xsl));
    assertFalse(exception.getProblems().isEmpty());
  }

  @Test
  void testPdfs_CanBePrintedInParallel() throws Exception {
    final String xsl = xsl(TEMPLATE);
    final NoticeDocument notice = notice();
    final ExecutorService executor = Executors.newFixedThreadPool(8);
    try {
      final List<Callable<String>> jobs = new ArrayList<>();
      for (int i = 0; i < 24; i++) {
        jobs.add(() -> textOf(viewer(true, true).generatePdfBytes("en", "pdf-test", notice, xsl)));
      }
      final String expected = textOf(viewer(true, true).generatePdfBytes("en", "pdf-test", notice,
          xsl));
      for (Future<String> result : executor.invokeAll(jobs)) {
        assertEquals(expected, result.get());
      }
    } finally {
      executor.shutdown();
    }
  }

  @Test
  void testAPdfFile_IsWrittenWhole() throws Exception {
    final Path folder = Files.createTempDirectory("pdf-test");
    final Path file = viewer(true, true).generatePdfFile("en", "pdf-test", notice(),
        xsl(TEMPLATE), folder.resolve("notice.pdf"));
    try (PDDocument document = Loader.loadPDF(file.toFile())) {
      assertTrue(document.getNumberOfPages() > 0);
    }
    try (java.util.stream.Stream<Path> files = Files.list(folder)) {
      assertEquals(List.of(file), files.collect(java.util.stream.Collectors.toList()));
    }
  }

  @Test
  void testANoticeOfSdk1_HasNoPdf() throws Exception {
    final NoticeDocument notice =
        new NoticeDocument(Files.readString(SDK1_NOTICE, NoticeViewerConstants.DEFAULT_CHARSET));
    assertThrows(UnsupportedOperationException.class, () -> viewer(true, true)
        .generatePdfXsl("en", null, notice, SDK_ROOT_DIR, null, false));
  }

  /**
   * The labels of the SDK, with or without the labels that the PDF adds (see {@link #PDF_LABELS}),
   * whether the SDK has them or not; when with, they are in English in every language.
   */
  private static URIResolver labels(final boolean pdfLabels) {
    final URIResolver sdk = new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR);
    return (href, base) -> {
      final DOMSource source = (DOMSource) sdk.resolve(href, base);
      if (href.matches(".*auxiliary_[a-z]+\\.xml")) {
        final Document document = (Document) source.getNode();
        final NodeList entries = document.getElementsByTagName("entry");
        for (int i = entries.getLength() - 1; i >= 0; i--) {
          final Element entry = (Element) entries.item(i);
          if (PDF_LABELS.containsKey(entry.getAttribute("key"))) {
            entry.getParentNode().removeChild(entry);
          }
        }
        if (pdfLabels) {
          PDF_LABELS.forEach((key, title) -> {
            final Element entry = document.createElement("entry");
            entry.setAttribute("key", key);
            entry.setTextContent(title);
            document.getDocumentElement().appendChild(entry);
          });
        }
      }
      return source;
    };
  }

  private static void collectTitles(final PDOutlineNode node, final String indent,
      final List<String> titles) {
    if (node == null) {
      return;
    }
    for (PDOutlineItem item : node.children()) {
      titles.add(indent + item.getTitle());
      collectTitles(item, indent + "> ", titles);
    }
  }

  /** The text of a page, without the running header, which is the first line from page 2. */
  private static String textOfPage(final PDDocument pdf, final int page) throws IOException {
    final String text = pageWithRunningHeader(pdf, page);
    return page == 1 ? text : text.substring(text.indexOf('\n') + 1);
  }

  /** The text of a page, with the running header from page 2. */
  private static String pageWithRunningHeader(final PDDocument pdf, final int page)
      throws IOException {
    final PDFTextStripper stripper = new PDFTextStripper();
    stripper.setStartPage(page);
    stripper.setEndPage(page);
    return stripper.getText(pdf).replaceAll("[ \t]+", " ");
  }

  /** Where the first word that starts with a text starts, in points from the left edge of the page. */
  private static float xOf(final PDDocument pdf, final String text) throws IOException {
    final List<Float> found = new ArrayList<>();
    final PDFTextStripper stripper = new PDFTextStripper() {
      @Override
      protected void writeString(final String string, final List<TextPosition> positions)
          throws IOException {
        if (found.isEmpty() && string.startsWith(text)) {
          found.add(positions.get(0).getXDirAdj());
        }
        super.writeString(string, positions);
      }
    };
    stripper.getText(pdf);
    assertFalse(found.isEmpty(), text);
    return found.get(0);
  }

  /**
   * The addresses of the links of a page to the web, each once: a link printed on two lines has a
   * part on each, with the same address.
   */
  private static List<String> linkTargets(final PDDocument pdf, final int page) throws IOException {
    final List<String> targets = new ArrayList<>();
    for (String link : links(pdf, page)) {
      if (targets.isEmpty() || !targets.get(targets.size() - 1).equals(link)) {
        targets.add(link);
      }
    }
    return targets;
  }

  /** A PDF without summary and table of contents, so that the notice starts on page 1. */
  private static byte[] onePage(final String template, final NoticeDocument notice) throws Exception {
    return viewer(false, false).generatePdfBytes("en", "pdf-test", notice, xsl(template));
  }

  /** The font of the first character of the first text of the PDF that starts with the given text. */
  private static String fontOf(final PDDocument pdf, final String text) throws IOException {
    final List<String> fonts = fontsOf(pdf, text);
    assertFalse(fonts.isEmpty(), text);
    return fonts.get(0);
  }

  /** The font of the first character of the last text of the PDF that starts with the given text. */
  private static String fontOfLast(final PDDocument pdf, final String text) throws IOException {
    final List<String> fonts = fontsOf(pdf, text);
    assertFalse(fonts.isEmpty(), text);
    return fonts.get(fonts.size() - 1);
  }

  private static List<String> fontsOf(final PDDocument pdf, final String text) throws IOException {
    final List<String> fonts = new ArrayList<>();
    final PDFTextStripper stripper = new PDFTextStripper() {
      @Override
      protected void writeString(final String string, final List<TextPosition> positions)
          throws IOException {
        // A word can be printed in several pieces, each in its own font: the text is looked for in each.
        for (int i = 0; i < positions.size(); i++) {
          if (string.startsWith(text, i)) {
            fonts.add(positions.get(i).getFont().getName());
          }
        }
        super.writeString(string, positions);
      }
    };
    stripper.getText(pdf);
    return fonts;
  }

  /** The addresses of the links of a page to the web. */
  private static List<String> links(final PDDocument pdf, final int page) throws IOException {
    final List<String> links = new ArrayList<>();
    for (PDAnnotation annotation : pdf.getPage(page - 1).getAnnotations()) {
      if (annotation instanceof PDAnnotationLink
          && ((PDAnnotationLink) annotation).getAction() instanceof PDActionURI) {
        links.add(((PDActionURI) ((PDAnnotationLink) annotation).getAction()).getURI());
      }
    }
    return links;
  }

  private static int pageWith(final PDDocument pdf, final String text) throws IOException {
    for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
      if (textOfPage(pdf, page).contains(text)) {
        return page;
      }
    }
    return -1;
  }

  private static String textOf(final byte[] pdf) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(document).replaceAll("[ \t]+", " ");
    }
  }

  private static NoticeDocument notice() throws Exception {
    return new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET));
  }

  /**
   * A viewer with the labels of the SDK, without the labels that the PDF adds whether the SDK has
   * them or not, so that the tests do not depend on them; the tests of the part titles and of the
   * TED link use {@link #labels(boolean)} with them.
   */
  private static NoticeViewer viewer(final boolean summary, final boolean tableOfContents) {
    return viewer(summary, tableOfContents, labels(false));
  }

  private static NoticeViewer viewer(final boolean summary, final boolean tableOfContents,
      final URIResolver labels) {
    return NoticeViewer.Builder
        .create()
        .withUriResolver(labels)
        .withPdfSummary(summary)
        .withPdfTableOfContents(tableOfContents)
        .build();
  }

  private static String xsl(final String template) {
    return XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateString(SDK_VERSION, template, XslGenerator.PDF,
            NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS, true);
  }

  private static byte[] pdf(final String template) throws Exception {
    return viewer(true, true).generatePdfBytes("en", "pdf-test", notice(), xsl(template));
  }

  /** The XSL-FO that the stylesheet writes, before FOP prints it. */
  private static XdmNode fo(final Processor processor, final String template) throws Exception {
    final String fo = viewer(true, true).generateHtmlString("en", "pdf-test", notice(),
        xsl(template));
    return processor.newDocumentBuilder()
        .build(new javax.xml.transform.stream.StreamSource(new java.io.StringReader(fo)));
  }
}
