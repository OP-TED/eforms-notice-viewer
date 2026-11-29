<#--
	FreeMarkerTemplate.NOTICE_HEADER
	Used by MarkupGenerator.composeNoticeHeader

	Writes the header of the notice, which the page shows above its tabs, laid out as the design system's page
	header. From top to bottom:
	- the first row of facts: where the notice comes from and its form type on the left, its notice type on the right;
	- the heading, then the subheading, then the other lines of the header section;
	- the second row of facts: what is bought on the left, where and when the notice was published on the right.

	Parameters:
	- parts: for each part of the header that the view template displays, the call of the line that displays it,
	         by the name of the part as the view template writes it, such as PUBLICATION-DATE.
	- lines: the calls of the other lines of the header section, in the order they are written.

	Every line displays itself as a section, as all lines do (see fragment_definition.ftl): the header only places
	them. A fact shows its value; its caption is for screen readers (see style.css). TITLE, the title of the notice,
	is the title of the page (see output_file.ftl). When the view template has no header section, nothing is written.
-->
<#assign topStartParts = ["COUNTRY", "FORM-TYPE"]>
<#assign topEndParts = ["NOTICE-TYPE"]>
<#assign bottomStartParts = ["MAIN-NATURE", "MAIN-CLASSIFICATION"]>
<#assign bottomEndParts = ["PUBLICATION-NUMBER", "OJ-ISSUE", "PUBLICATION-DATE"]>
<#assign topStart = topStartParts?filter(part -> parts[part]??)>
<#assign topEnd = topEndParts?filter(part -> parts[part]??)>
<#assign bottomStart = bottomStartParts?filter(part -> parts[part]??)>
<#assign bottomEnd = bottomEndParts?filter(part -> parts[part]??)>

<#-- A list of facts, one item for each part, in the order given, with the class of its place; nothing for no part. -->
<#macro facts names place>
	<#if names?has_content>
	<ul class="facts ${place}">
		<#list names as name>
		<li class="fact">${parts[name]}</li>
		</#list>
	</ul>
	</#if>
</#macro>

<#if parts?has_content || lines?has_content>
<header class="notice-header">
	<#if parts["TITLE"]??>
	<div class="title">${parts["TITLE"]}</div>
	</#if>
	<#if topStart?has_content || topEnd?has_content>
	<div class="top-facts">
		<@facts names=topStart place="start"/>
		<@facts names=topEnd place="end"/>
	</div>
	</#if>
	<#if parts["HEADING"]??>
	<div class="heading" role="heading" aria-level="1">${parts["HEADING"]}</div>
	</#if>
	<#if parts["SUBHEADING"]??>
	<div class="subheading">${parts["SUBHEADING"]}</div>
	</#if>
	<#if lines?has_content>
	<div class="lines">
		<#list lines as line>
		${line}
		</#list>
	</div>
	</#if>
	<#if bottomStart?has_content || bottomEnd?has_content>
	<div class="bottom-facts">
		<@facts names=bottomStart place="start"/>
		<@facts names=bottomEnd place="end"/>
	</div>
	</#if>
</header>
</#if>
