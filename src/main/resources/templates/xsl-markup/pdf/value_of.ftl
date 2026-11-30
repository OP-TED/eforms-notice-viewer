<#--
	FreeMarkerTemplate.VALUE_OF_PDF
	Used by MarkupGenerator.renderVariableExpression

	Writes the value of an expression; several values are separated by commas. As in HTML (see
	html/value_of.ftl), the field type of the value decides how it is written:
	- email: each address is a link (l:link) to mailto: and the address;
	- url: each web address is a link to itself, with "http://" in front of an address without "http://",
	  "https://" or "ftp://";
	- id and id-ref: the identifiers are in a monospace font (l:mono);
	- any other type: the value as it is.
	An apostrophe in a link is written %27, because output_file.ftl puts the address between apostrophes.
-->
<#assign fieldType = type!"">
<#if fieldType == "email">
<xsl:for-each select="${expression}"><xsl:if test="position() gt 1"><xsl:value-of select="', '"/></xsl:if><l:link href="{replace(concat('mailto:', normalize-space(.)), '''', '%27')}"><xsl:value-of select="."/></l:link></xsl:for-each>
<#elseif fieldType == "url">
<xsl:for-each select="${expression}"><xsl:if test="position() gt 1"><xsl:value-of select="', '"/></xsl:if><l:link href="{replace(if (matches(normalize-space(.), '^(https?|ftp)://', 'i')) then normalize-space(.) else concat('http://', normalize-space(.)), '''', '%27')}"><xsl:value-of select="."/></l:link></xsl:for-each>
<#elseif fieldType == "id" || fieldType == "id-ref">
<l:mono><xsl:value-of separator=", " select="${expression}"/></l:mono>
<#else>
<xsl:value-of separator=", " select="${expression}"/>
</#if>
