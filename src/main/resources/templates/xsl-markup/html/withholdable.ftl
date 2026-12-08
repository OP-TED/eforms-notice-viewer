<#--
    FreemarkerTemplate.WITHHOLDABLE
    Used by MarkupGenerator.renderWithholdableField, for the HTML page and the JSON output

    The value of a field that can be withheld from publication. When a notice withholds such a field, the published
    notice holds a masking value in its place (such as "unpublished" or -1). When any of the elements of the field that
    the template displays is masked, its non-disclosure information is displayed instead of the whole value. Otherwise
    the value is displayed as it is. Only this value is replaced: the rest of the line is displayed as it is.

    The condition is the privacy property isMasked, not wasWithheld or isWithheld:
    - a notice published before its disclosure date still holds the masking values when it is displayed after that
      date, when isWithheld is already false;
    - a notice published again after the disclosure date holds the real values, while wasWithheld is still true.
    For a field that can be withheld only for some of its elements, such as the organisation fields of the group
    "eop-info" (withheld for tenderers and subcontractors, never for buyers), isMasked concerns only the elements that
    satisfy the withholding condition of the field.

    Available variables:
    - value: The markup of the value
    - masked: The condition that is true when any of the elements of the field that the template displays is masked;
      it is escaped here, as it is written into an attribute
    - nonDisclosureInformation: The markup of the non-disclosure information of the field (see
      non_disclosure_information.ftl)
-->
<xsl:choose><xsl:when test="${masked?xml}">${nonDisclosureInformation}</xsl:when><xsl:otherwise>${value}</xsl:otherwise></xsl:choose>