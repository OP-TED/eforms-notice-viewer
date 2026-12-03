<#--
	FreeMarkerTemplate.NOTICE_HEADER
	Used by MarkupGenerator.composeNoticeHeader

	Writes the header of the notice, which the page shows above its tabs, laid out as the design system's page
	header:
	- on the left, the heading, the subheading and the other lines of the header section, as the view template writes
	  them;
	- on the right, next to the heading, where and when the notice was published (OJ-ISSUE, then PUBLICATION-DATE),
	  each under its caption;
	- under both, what is bought (MAIN-NATURE) and the notice type (NOTICE-TYPE).
	On a narrow page, the publication facts come between the subheading and the other lines (see style.css).
	The heading and the subheading already show the country, the form type, the publication number and the main
	classification of most notices, so the header does not repeat these parts as facts. The view template still
	provides them for other viewers; the PDF of this one prints the publication number in the footer of its pages.

	Parameters:
	- parts: for each part of the header that the view template displays, the call of the line that displays it,
	         by the name of the part as the view template writes it, such as PUBLICATION-DATE.
	- lines: the calls of the other lines of the header section, in the order they are written.

	Every line displays itself as a section, as all lines do (see fragment_definition.ftl): the header only places
	them. The notice type and the main nature show their values; their captions are for screen readers (see
	style.css). TITLE, the title of the notice, is the title of the page (see output_file.ftl). When the view template
	has no header section, nothing is written; when the header displays nothing that the page shows, the page does
	not show it (see style.css).
-->
<#assign publicationParts = ["OJ-ISSUE", "PUBLICATION-DATE"]?filter(part -> parts[part]??)>
<#assign kindParts = ["MAIN-NATURE", "NOTICE-TYPE"]?filter(part -> parts[part]??)>
<#assign headings = parts["HEADING"]?? || parts["SUBHEADING"]??>

<#-- A list of facts, one item for each part, in the order given, with the class of its place; nothing for no part.
     Each item also has the class of its part, such as "main-nature". -->
<#macro facts names place>
	<#if names?has_content>
	<ul class="facts ${place}">
		<#list names as name>
		<li class="fact ${name?lower_case}">${parts[name]}</li>
		</#list>
	</ul>
	</#if>
</#macro>

<#if parts?has_content || lines?has_content>
<header class="notice-header">
	<#if parts["TITLE"]??>
	<div class="title">${parts["TITLE"]}</div>
	</#if>
	<#if headings || publicationParts?has_content || lines?has_content>
	<div class="headline">
		<#if headings>
		<div class="headings">
			<#if parts["HEADING"]??>
			<div class="heading" role="heading" aria-level="1">${parts["HEADING"]}</div>
			</#if>
			<#if parts["SUBHEADING"]??>
			<div class="subheading">${parts["SUBHEADING"]}</div>
			</#if>
		</div>
		</#if>
		<@facts names=publicationParts place="publication"/>
		<#if lines?has_content>
		<div class="lines">
			<#list lines as line>
			${line}
			</#list>
		</div>
		</#if>
	</div>
	</#if>
	<@facts names=kindParts place="kind"/>
</header>
</#if>
