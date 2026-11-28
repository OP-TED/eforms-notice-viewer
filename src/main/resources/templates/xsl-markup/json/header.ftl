<#--
	FreeMarkerTemplate.NOTICE_HEADER_JSON
	Used by MarkupGenerator.composeNoticeHeader

	Writes the header of the notice as the member "header" of the response, in the XML representation of JSON (see
	output_file.ftl), as plain text. An application lays the header out itself:
	- "parts": one entry for each time the line of a part displays something, in the order of the parts, with the
	  name of the part as the view template writes it ("part"), its caption ("caption", empty without one) and its
	  value ("value"). A part that displays nothing has no entry; a part whose line repeats has one entry each time.
	- "lines": the other lines of the header section, each with its caption, its value and the lines nested in it.

	Parameters:
	- parts: for each part of the header that the view template displays, the call of the line that displays it,
	         by the name of the part as the view template writes it, such as PUBLICATION-DATE.
	- lines: the calls of the other lines of the header section, in the order they are written.

	Every line displays itself as a section, as all lines do (see fragment_definition.ftl); the templates in mode
	"header-part" and "header-line" (see output_file.ftl) read the caption and the value from it. The variables that
	hold the sections have names that start with "__", which cannot be declared in EFX, so that they cannot hide a
	variable of the view template from the lines after them.
-->
<fn:map key="header">
	<fn:array key="parts">
		<#list parts as name, call>
		<xsl:variable name="__part-${name}" as="document-node()">
			<xsl:document>
				${call}
			</xsl:document>
		</xsl:variable>
		<xsl:apply-templates select="$__part-${name}/section" mode="header-part">
			<xsl:with-param name="name" select="'${name}'"/>
		</xsl:apply-templates>
		</#list>
	</fn:array>
	<xsl:variable name="__lines" as="document-node()">
		<xsl:document>
			<#list lines as line>
			${line}
			</#list>
		</xsl:document>
	</xsl:variable>
	<fn:array key="lines">
		<xsl:apply-templates select="$__lines/section" mode="header-line"/>
	</fn:array>
</fn:map>
