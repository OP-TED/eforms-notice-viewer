<#--
    FreemarkerTemplate.NON_DISCLOSURE_INFORMATION_PDF
    Used by MarkupGenerator.renderNonDisclosureInformation, for the PDF, which MarkupGenerator.renderWithholdableField
    also calls (see withholdable.ftl)

    The non-disclosure information of fields that a notice withholds from publication: what a line displays in the
    place of a masked value. Today it is the label "undisclosed", marked for the box that output_file.ftl prints it in,
    as on the HTML page.

    Available variables:
    - label: The markup of the label "undisclosed"
-->
<l:undisclosed>${label}</l:undisclosed>
