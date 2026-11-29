<#--
	FreeMarkerTemplate.VALUE_OF_PDF
	Used by MarkupGenerator.renderVariableExpression

	Writes the value of an expression; several values are separated by commas.
-->
<xsl:value-of separator=", " select="${expression}"/>
