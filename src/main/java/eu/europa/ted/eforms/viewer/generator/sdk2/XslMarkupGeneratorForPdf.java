package eu.europa.ted.eforms.viewer.generator.sdk2;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.tuple.Pair;
import eu.europa.ted.eforms.sdk.component.SdkComponent;
import eu.europa.ted.eforms.sdk.component.SdkComponentType;
import eu.europa.ted.eforms.viewer.enums.FreemarkerTemplate;
import eu.europa.ted.efx.interfaces.Parameter;
import eu.europa.ted.efx.interfaces.TranslatorContext;
import eu.europa.ted.efx.interfaces.TranslatorOptions;
import eu.europa.ted.efx.model.expressions.Expression;
import eu.europa.ted.efx.model.expressions.scalar.NumericExpression;
import eu.europa.ted.efx.model.expressions.scalar.StringExpression;
import eu.europa.ted.efx.model.templates.Conditional;
import eu.europa.ted.efx.model.templates.FieldPrivacy;
import eu.europa.ted.efx.model.templates.FragmentOutline;
import eu.europa.ted.efx.model.templates.HeaderPart;
import eu.europa.ted.efx.model.templates.Markup;
import eu.europa.ted.efx.model.types.FieldTypes;

/**
 * Generates an XSL transformation that writes the notice as XSL-FO, which Apache FOP prints as a
 * PDF. It has its own templates (xsl-markup/pdf), written for the printed page.
 *
 * <p>The templates of the lines write each line as an element of a small vocabulary of their own
 * (namespace "http://ted.europa.eu/efx/layout"): what the line is (its style, levels, number and
 * id), its caption and its content, and the lines nested in it. The output file then lays these
 * lines out on pages in a second pass (see output_file.ftl), where it knows what a line contains:
 * which lines are nested in it, which heading it is under, and what follows it.
 */
@SdkComponent(versions = {"2"}, componentType = SdkComponentType.MARKUP_GENERATOR,
    qualifier = "pdf")
public class XslMarkupGeneratorForPdf extends XslMarkupGenerator {

  public XslMarkupGeneratorForPdf(TranslatorOptions translatorOptions) {
    super(translatorOptions);
  }

  @Override
  public Markup composeNoticeHeader(final Map<HeaderPart, Markup> parts, final List<Markup> lines,
      final TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.NOTICE_HEADER_PDF,
        Pair.of("parts", headerPartsByName(parts)),
        Pair.of("lines", markupsListToStringList(lines)));
  }

  @Override
  public Markup composeOutputFile(final List<Markup> globals, final List<Markup> main,
      final List<Markup> summary, final List<Markup> navigation, final Markup header,
      final List<Markup> fragments) {
    final Markup unformattedMarkup = generateMarkup(
        FreemarkerTemplate.OUTPUT_FILE_PDF,
        Pair.of("translations", translations),
        Pair.of("globals", markupsListToStringList(globals)),
        Pair.of("header", header.script),
        Pair.of("summary", markupsListToStringList(summary)),
        Pair.of("navigation", markupsListToStringList(navigation)),
        Pair.of("body", markupsListToStringList(main)),
        Pair.of("templates", markupsListToStringList(fragments)),
        Pair.of("decimalSeparator", translatorOptions.getDecimalFormat().getDecimalSeparator()),
        Pair.of("groupingSeparator", translatorOptions.getDecimalFormat().getGroupingSeparator()),
        Pair.of("udfNamespace", translatorOptions.getUserDefinedFunctionNamespace()));
    // Not reformatted: reformatting would drop the spaces that free text writes between values.
    return unformattedMarkup;
  }

  @Override
  public Markup composeFragmentDefinition(String name, FragmentOutline outline,
      List<Conditional> conditionals, Markup caption, Markup content, Markup children,
      Set<Parameter> parameters, TranslatorContext translatorContext) {
    return generateMarkup(
        FreemarkerTemplate.FRAGMENT_DEFINITION_PDF,
        Pair.of("conditionals", conditionals.stream()
            .map(conditional -> Map.of(
                "condition", conditional.getCondition().getScript(),
                "caption", conditional.getCaption().script,
                "content", conditional.getMarkup().script))
            .collect(Collectors.toList())),
        Pair.of("caption", caption.script),
        Pair.of("content", content.script),
        Pair.of("children", children.script),
        Pair.of("name", name),
        Pair.of("number", outline.getNumber()),
        Pair.of("navIdBody", outline.getNavIdBody()),
        Pair.of("style", styleOf(outline.getKind())),
        Pair.of("nestingLevel", outline.getNestingLevel()),
        Pair.of("headingLevel", outline.getHeadingLevel()),
        Pair.of("parameters", parameters));
  }

  @Override
  public Markup renderVariableExpression(final Expression valueReference, final FieldTypes fieldType,
      TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.VALUE_OF_PDF,
        Pair.of("expression", valueReference.getScript()),
        Pair.of("type", fieldTypeName(fieldType)));
  }

  /** As on the HTML page. */
  @Override
  public Markup renderWithholdableField(final Markup value, final FieldPrivacy privacy,
      final TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.WITHHOLDABLE_PDF,
        Pair.of("value", value.script),
        Pair.of("masked", privacy.isMasked().getScript()),
        Pair.of("nonDisclosureInformation",
            this.renderNonDisclosureInformation(List.of(privacy), translatorContext).script));
  }

  /** As on the HTML page, with the label marked for the box that output_file.ftl prints it in. */
  @Override
  public Markup renderNonDisclosureInformation(final List<FieldPrivacy> privacies,
      final TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.NON_DISCLOSURE_INFORMATION_PDF,
        Pair.of("label", this.renderLabelFromKey(
            new StringExpression("'" + UNDISCLOSED_LABEL_KEY + "'"), translatorContext).script));
  }

  @Override
  public Markup renderLabelFromKey(final StringExpression key, NumericExpression quantity,
      TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.LABEL_FROM_KEY_PDF,
        Pair.of("key", key.getScript()),
        Pair.of("quantity", quantity.getScript()));
  }

  @Override
  public Markup renderLabelFromExpression(final Expression expression, NumericExpression quantity,
      TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.LABEL_FROM_EXPRESSION_PDF,
        Pair.of("expression", expression.getScript()),
        Pair.of("variableSuffix", String.valueOf(++variableCounter)),
        Pair.of("quantity", quantity.getScript()));
  }

  /** Free text keeps its ordinary spaces in print. */
  @Override
  public Markup renderFreeText(final String freeText, TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.FREE_TEXT_PDF, Pair.of("freeText", freeText));
  }

  @Override
  public Markup renderHyperlink(Markup label, StringExpression url,
      TranslatorContext translatorContext) {
    return generateMarkup(FreemarkerTemplate.HYPERLINK_PDF,
        Pair.of("label", label.script),
        Pair.of("url", url.getScript()));
  }

  @Override
  public Markup renderLineBreak(TranslatorContext translatorContext) {
    return new Markup("<l:br/>");
  }
}
