<#--
	FreeMarkerTemplate.HYPERLINK_PDF
	Used by MarkupGenerator.renderHyperlink

	Writes a link (see output_file.ftl, which prints it as a link of the PDF). A value in its text that is a link
	because of its field type (see value_of.ftl) is printed as text only.
-->
<l:link href="{${url}}">${label}</l:link>
