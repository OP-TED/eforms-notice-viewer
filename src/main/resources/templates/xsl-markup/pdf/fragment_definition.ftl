<#--
	FreeMarkerTemplate.FRAGMENT_DEFINITION_PDF
	Used by MarkupGenerator.composeFragmentDefinition

	Writes a fragment as an xsl:template. A displayed line is written as an element l:line of the layout vocabulary
	(see output_file.ftl, which lays the lines out on pages):
	- style:   "heading", "normal" or "bulleted";
	- nesting: its nesting level where it is displayed;
	- heading: for a heading, its heading level where it is displayed;
	- number:  its outline number, when lines are nested in it;
	- id:      for a line with a navigation id, the same id as in html/fragment_definition.ftl, which the navigation
	           entries link to;
	then its own text in l:text (its caption in l:caption and its content in l:content, when it has a caption), then
	the lines nested in it.
	A fragment that is not displayed itself (a line that invokes a template, or a template that holds lines) writes
	only what its lines write.

	The parameters are those of html/fragment_definition.ftl.
-->

<#macro lineText>
	<#if conditionals?? && conditionals?size gt 0>
		<xsl:choose>
			<#list conditionals as item>
				<xsl:when test="${item.condition?xml}">
					<@captionedContent caption=item.caption content=item.content/>
				</xsl:when>
			</#list>
			<xsl:otherwise>
				<@captionedContent caption=caption content=content/>
			</xsl:otherwise>
		</xsl:choose>
	<#else>
		<@captionedContent caption=caption content=content/>
	</#if>
</#macro>

<#macro captionedContent caption content>
	<#if caption?has_content>
		<l:caption>${caption}</l:caption><l:content>${content}</l:content>
	<#else>
		${content}
	</#if>
</#macro>

<xsl:template name="${name}">
	<#if parameters??>
		<#list parameters as parameter>
			<xsl:param name="${parameter.name}" />
		</#list>
	</#if>
	<xsl:param name="__navIdPrefix" />
	<xsl:param name="__nestingLevelOffset" />
	<xsl:param name="__headingLevelOffset" />
	<#if style?has_content>
		<l:line style="${style}" nesting="{$__nestingLevelOffset + ${nestingLevel?c}}"
			<#if headingLevel gt 0>heading="{$__headingLevelOffset + ${headingLevel?c}}"</#if>
			<#if number?has_content && children?has_content>number="${number}"</#if>
			<#if navIdBody?has_content>id="{concat($__navIdPrefix, '${navIdBody}', '-', generate-id())}"</#if>>
			<l:text><@lineText/></l:text>
			${children}
		</l:line>
	<#else>
		<@lineText/>
		${children}
	</#if>
</xsl:template>
