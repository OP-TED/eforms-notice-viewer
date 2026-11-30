<#--
    FreemarkerTemplate.HYPERLINK
    Used by MarkupGenerator.renderHyperlink

    A link that the template asks for. Its text can hold a value that is a link because of its field type (see
    value_of.ftl); in this link, such a value is plain text (see common/without_links.ftl).

    Available variables:
    - label: The markup of the text of the link
    - url: The expression of the address of the link
    - variableSuffix: A number that makes the name of the variable that holds the text unique
-->
<a href="{${url}}"><xsl:variable name="link-text-${variableSuffix}">${label}</xsl:variable><xsl:apply-templates select="$link-text-${variableSuffix}/node()" mode="efx:without-links"/></a>
