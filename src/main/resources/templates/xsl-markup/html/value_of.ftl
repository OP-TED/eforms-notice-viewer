<#--
    FreemarkerTemplate.VALUE_OF
    Used by MarkupGenerator.renderVariableExpression

    Evaluates the given expression and displays its value; several values are separated by commas.
    How a value is displayed depends on the field type of the value:
    - email: each address is a mailto: link;
    - url: each web address is a link to itself; an address without "http://", "https://" or "ftp://" is
      linked with "http://" in front of it, as on the TED website, so that no other kind of link (such as
      "javascript:") can come from a notice;
    - id and id-ref: the identifiers are in a monospace font (class "identifier");
    - any other type: the value as it is.

    Available variables:
    - expression: The variable expression to render
    - type: The name of the field type of the value, such as "email" (see FieldTypes)
-->
<#assign fieldType = type!"">
<#if fieldType == "email">
<span class="value"><xsl:for-each select="${expression}"><xsl:if test="position() gt 1"><xsl:value-of select="', '"/></xsl:if><a href="mailto:{normalize-space(.)}"><xsl:value-of select="."/></a></xsl:for-each></span>
<#elseif fieldType == "url">
<span class="value"><xsl:for-each select="${expression}"><xsl:if test="position() gt 1"><xsl:value-of select="', '"/></xsl:if><a href="{if (matches(normalize-space(.), '^(https?|ftp)://', 'i')) then normalize-space(.) else concat('http://', normalize-space(.))}"><xsl:value-of select="."/></a></xsl:for-each></span>
<#elseif fieldType == "id" || fieldType == "id-ref">
<span class="value identifier"><xsl:value-of separator=", " select="${expression}"/></span>
<#else>
<span class="value"><xsl:value-of separator=", " select="${expression}"/></span>
</#if>
