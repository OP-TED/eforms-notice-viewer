<#--
    FreemarkerTemplate.NON_DISCLOSURE_INFORMATION
    Used by MarkupGenerator.renderNonDisclosureInformation, for the HTML page and the JSON output, which
    MarkupGenerator.renderWithholdableField also calls (see withholdable.ftl)

    The non-disclosure information of fields that a notice withholds from publication: what a line displays in the
    place of a masked value. Today it is the label "undisclosed", in a box (class "undisclosed", see style.css), so that
    it does not look like a value of the notice.

    Available variables:
    - label: The markup of the label "undisclosed"
-->
<span class="undisclosed">${label}</span>
