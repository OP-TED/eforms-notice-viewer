<#--
	FreeMarkerTemplate.NOTICE_HEADER_PDF
	Used by MarkupGenerator.composeNoticeHeader

	Writes the header of the notice in the layout vocabulary (see output_file.ftl): an element l:part for each part
	that the view template displays, with its name as the view template writes it, holding the lines that display
	it; then the other lines of the header section in l:lines. When the view template has no header section, nothing
	is written.

	Parameters: those of html/header.ftl.
-->
<#if parts?has_content || lines?has_content>
<l:header>
	<#list parts as name, call>
	<l:part name="${name}">${call}</l:part>
	</#list>
	<l:lines>
		<#list lines as line>
		${line}
		</#list>
	</l:lines>
</l:header>
</#if>
