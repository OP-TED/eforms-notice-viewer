package eu.europa.ted.eforms.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.xml.sax.SAXException;
import eu.europa.ted.eforms.NoticeDocument;
import eu.europa.ted.eforms.viewer.generator.XslGenerator;
import eu.europa.ted.eforms.viewer.util.xml.TranslationUriResolver;
import eu.europa.ted.efx.EfxTranslatorOptions;
import eu.europa.ted.efx.interfaces.TranslatorOptions;
import eu.europa.ted.efx.model.DecimalFormat;

/**
 * Renders EFX 2 templates containing expression blocks, with and without format options, and checks
 * the text displayed for the values of a real notice.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "Disabled on CI: Downloads SDK from internet")
@DisabledIfEnvironmentVariable(named = "bamboo_buildKey", matches = ".*",
    disabledReason = "Disabled on Bamboo: Downloads SDK from internet")
class FormattedExpressionBlockTest {

  private static final String SDK_VERSION = "2.0";
  private static final Path SDK_ROOT_DIR = NoticeViewerConstants.DEFAULT_SDK_ROOT_DIR;
  private static final Path NOTICE =
      Path.of("src", "test", "resources", "xml", SDK_VERSION, "16_cn_24_maximal-test.xml");

  @BeforeAll
  public static void setUp() {
    System.setProperty(NoticeViewerConstants.TEMPLATES_ROOT_DIR_PROPERTY, "target/templates");
  }

  // The notice has an estimated value of 9999999.99 EUR (BT-27-Procedure), was issued on
  // 2023-03-23+01:00 at 20:59:32+01:00 (BT-05), and has eight lots with a submission deadline on
  // 2023-05-22+01:00 (BT-131(d)-Lot), 60 days after the notice was issued. Two of the lots have a
  // planned duration (BT-36-Lot): 43 and 3 months. The SDK has no plural labels for the units yet. As a
  // contract notice, it has no results: the total value of the notice results (BT-161-NoticeResult) is
  // absent.

  @Test
  void testNumberWithDecimals() throws Exception {
    assertEquals("9,999,999.99", render("${BT-27-Procedure|2 no-unit}"));
  }

  @Test
  void testNumberWithoutDecimals_IsRounded() throws Exception {
    assertEquals("10,000,000", render("${BT-27-Procedure|0 no-unit}"));
  }

  @Test
  void testNumberWithoutDecimals_HasUpToNine() throws Exception {
    assertEquals("9,999,999.99", render("${BT-27-Procedure|no-unit}"));
  }

  /**
   * A number exactly halfway is rounded up, as the EFX function round does, and not to the even result, as
   * format-number does.
   */
  @Test
  void testNumberHalfway_IsRoundedUp() throws Exception {
    assertEquals("0.13 0.12", render("${0.125|2} ${format-number(0.125, '#,##0.00')}"));
  }

  /**
   * Without a number of decimals, a number is displayed as it is, without rounding: a large amount keeps its
   * last decimals.
   */
  @Test
  void testLargeNumberWithoutDecimals_IsDisplayedAsItIs() throws Exception {
    assertEquals("250,000,000.13", render("${number('250000000.13')}"));
  }

  /** With a number of decimals, a large amount is rounded to them and keeps its value. */
  @Test
  void testLargeNumberWithDecimals_IsRoundedToThem() throws Exception {
    assertEquals("250,000,000.13", render("${number('250000000.13')|2}"));
  }

  @Test
  void testNumberWithConfiguredSeparators() throws Exception {
    assertEquals("9 999 999,99",
        render("ND-Root", "${BT-27-Procedure|2 no-unit}", new EfxTranslatorOptions(DecimalFormat.EFX_DEFAULT)));
  }

  @Test
  void testAmount_DisplaysItsCurrency() throws Exception {
    assertEquals("9,999,999.99 Euro", render("${BT-27-Procedure|2}"));
  }

  @Test
  void testAmountWithoutOptions_DisplaysItsCurrency() throws Exception {
    assertEquals("9,999,999.99 Euro", render("${BT-27-Procedure}"));
  }

  @Test
  void testExpression() throws Exception {
    assertEquals("20,000,000", render("${BT-27-Procedure * 2|0}"));
  }

  @Test
  void testDateShort() throws Exception {
    assertEquals("23/03/2023", render("${BT-05(a)-notice|short}"));
  }

  @Test
  void testDateMedium() throws Exception {
    assertEquals("23 Mar 2023", render("${BT-05(a)-notice|medium}"));
  }

  @Test
  void testDateLong() throws Exception {
    assertEquals("23 March 2023", render("${BT-05(a)-notice|long}"));
  }

  @Test
  void testDateWithoutOptions_IsShort() throws Exception {
    assertEquals("23/03/2023", render("${BT-05(a)-notice}"));
  }

  @Test
  void testTimeShort() throws Exception {
    assertEquals("20:59 +01:00", render("${BT-05(b)-notice|short}"));
  }

  @Test
  void testTimeMedium() throws Exception {
    assertEquals("20:59:32", render("${BT-05(b)-notice|medium}"));
  }

  @Test
  void testTimeLong() throws Exception {
    assertEquals("20:59:32 +01:00", render("${BT-05(b)-notice|long}"));
  }

  @Test
  void testDateTimeShort() throws Exception {
    assertEquals("23/03/2023 20:59 +01:00", render("${BT-05(b)-notice:dateTime|short}"));
  }

  @Test
  void testDateTimeMedium() throws Exception {
    assertEquals("23 Mar 2023 20:59:32", render("${BT-05(b)-notice:dateTime|medium}"));
  }

  @Test
  void testDateTimeLong() throws Exception {
    assertEquals("23 March 2023 20:59:32 +01:00", render("${BT-05(b)-notice:dateTime|long}"));
  }

  @Test
  void testDateTimeWithoutOptions_IsShort() throws Exception {
    assertEquals("23/03/2023 20:59 +01:00", render("${BT-05(b)-notice:dateTime}"));
  }

  /**
   * A function that takes and gives a date-time declares its parameter and its result with the
   * XSLT type of a date-time, so that the stylesheet compiles.
   */
  @Test
  void testDateTimeFunction() throws Exception {
    assertEquals("23 Mar 2023 20:59:32", renderTemplate(
        "LET date-time:?same(date-time:$moment) = $moment;\n"
            + "WITH ND-Root DISPLAY ${?same(BT-05(b)-notice:dateTime)|medium};\n"));
  }

  @Test
  void testListOfDates_FormatsEachValue() throws Exception {
    assertEquals(String.join(", ", Collections.nCopies(8, "22 May 2023")),
        render("${BT-131(d)-Lot|medium}"));
  }

  @Test
  void testDuration_DisplaysItsUnit() throws Exception {
    assertEquals("43 Month 3 Month", render("BT-36-Lot", "$value", NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS));
  }

  @Test
  void testCalculatedDuration_DisplaysMonths() throws Exception {
    assertEquals("43 Month", render("${BT-36-Lot[at 1]}"));
  }

  @Test
  void testCalculatedDuration_DisplaysDays() throws Exception {
    assertEquals("60 Day", render("${BT-131(d)-Lot[at 1] - BT-05(a)-notice}"));
  }

  /**
   * The time between two date-times has hours: from the issue of the notice to the first deadline
   * for requests (BT-1311, 14 October 2023 at 15:25:10) is 204 days and 18 hours, shown as 204.8 days.
   */
  @Test
  void testCalculatedDurationBetweenDateTimes_DisplaysDaysWithADecimal() throws Exception {
    assertEquals("204.8 Day",
        render("${BT-1311(t)-Lot[at 1]:dateTime - BT-05(b)-notice:dateTime}"));
  }

  /**
   * A number of decimals given in the format options applies to the days: 204 days and 18:25:38 hours are
   * 204.77 days.
   */
  @Test
  void testCalculatedDurationBetweenDateTimes_WithTwoDecimals() throws Exception {
    assertEquals("204.77 Day",
        render("${BT-1311(t)-Lot[at 1]:dateTime - BT-05(b)-notice:dateTime|2}"));
  }

  /**
   * A duration of zero months has no months, so its days are displayed: zero. A duration of months cannot be
   * divided by a duration of days, so it is converted to a duration of days first.
   */
  @Test
  void testCalculatedDurationOfZeroMonths_DisplaysZeroDays() throws Exception {
    assertEquals("0 Day", render("${BT-36-Lot[at 1] - P43M}"));
  }

  /** A negative duration keeps its sign: the deadline for requests is 204.8 days after the notice. */
  @Test
  void testCalculatedNegativeDuration_DisplaysItsSign() throws Exception {
    assertEquals("-204.8 Day",
        render("${BT-05(b)-notice:dateTime - BT-1311(t)-Lot[at 1]:dateTime}"));
  }

  /**
   * A number of days exactly half-way between two decimals is rounded up, alone and in a list: 30 hours are
   * 1.25 days, displayed as 1.3.
   */
  @Test
  void testCalculatedDurationHalfWay_IsRoundedUp() throws Exception {
    assertEquals("1.3 Day 1.3", render("${day-time-duration('PT30H')} ${[day-time-duration('PT30H')]|no-unit}"));
  }

  /** A negative number of days exactly half-way is rounded up too, towards zero: minus 30 hours are -1.2 days. */
  @Test
  void testCalculatedNegativeDurationHalfWay_IsRoundedUp() throws Exception {
    assertEquals("-1.2 Day", render("${day-time-duration('-PT30H')}"));
  }

  /** A negative duration of one hour is 0 days, without a minus sign, in a list too. */
  @Test
  void testCalculatedDurationsOfMinusOneHour_DisplayZero() throws Exception {
    assertEquals("0 Day 0", render("${day-time-duration('-PT1H')} ${[day-time-duration('-PT1H')]|no-unit}"));
  }

  @Test
  void testDurationsWithoutUnit_DisplayTheirNumbers() throws Exception {
    assertEquals("43, 3", render("${BT-36-Lot|no-unit}"));
  }

  @Test
  void testAbsentAmount_DisplaysNothing() throws Exception {
    assertEquals("", render("${BT-161-NoticeResult}"));
  }

  @Test
  void testAbsentNumber_DisplaysNothing() throws Exception {
    assertEquals("", render("${BT-161-NoticeResult|2 no-unit}"));
  }

  @Test
  void testAbsentCalculatedNumber_DisplaysNothing() throws Exception {
    assertEquals("", render("${BT-161-NoticeResult * 2}"));
  }

  @Test
  void testAttributeField() throws Exception {
    assertEquals("EUR", render("${BT-27-Procedure-Currency}"));
  }

  @Test
  void testContextAttributeFieldValue() throws Exception {
    assertEquals("EUR",
        render("BT-27-Procedure-Currency", "$value", NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS));
  }

  @Test
  void testNoFormatting_Number() throws Exception {
    assertEquals("9999999.99", render("${BT-27-Procedure|no-formatting}"));
  }

  @Test
  void testNoFormatting_Date() throws Exception {
    assertEquals("2023-03-23+01:00", render("${BT-05(a)-notice|no-formatting}"));
  }

  private static String render(String block)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    return render("ND-Root", block, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS);
  }

  /**
   * Renders a template line with the given context and block for the test notice, and returns the
   * text displayed, as a browser shows it: adjacent elements are not separated by spaces, so a missing
   * space between a value and its unit shows. The viewer displays the spaces of free text as
   * punctuation spaces (U+2008), which are compared here as ordinary spaces.
   */
  private static String render(String context, String block, TranslatorOptions options)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    return renderTemplate("WITH " + context + " DISPLAY " + block + ";\n", options);
  }

  private static String renderTemplate(String template)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    return renderTemplate(template, NoticeViewerConstants.DEFAULT_TRANSLATOR_OPTIONS);
  }

  /**
   * Renders a template for the test notice, and returns the text displayed, as render does.
   */
  private static String renderTemplate(String template, TranslatorOptions options)
      throws IOException, TransformerException, SAXException, ParserConfigurationException {
    final Path xsl = XslGenerator.Builder
        .create(new DependencyFactoryForUnitTesting(SDK_ROOT_DIR))
        .build()
        .generateFile(SDK_VERSION, "expression-block-test", template, options, true);
    final String html = NoticeViewer.Builder
        .create()
        .withXsltProfiler(false)
        .withEfxProfiler(false)
        .withUriResolver(new TranslationUriResolver(SDK_VERSION, SDK_ROOT_DIR))
        .build()
        .generateHtmlString("en", "expression-block-test",
            new NoticeDocument(Files.readString(NOTICE, NoticeViewerConstants.DEFAULT_CHARSET)),
            Files.readString(xsl, NoticeViewerConstants.DEFAULT_CHARSET));
    return Jsoup.parse(html).body().text().replace('\u2008', ' ').replaceAll("\\s+", " ").trim();
  }
}
