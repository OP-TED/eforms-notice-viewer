<#--
    Available variables:
    - translations: The available translations
    - globals: A list of variable and function declarations already rendered in XSLT.
    - header: The header of the notice (see header.ftl), or nothing when the view template has no header section.
    - body: The main content
    - templates: A list of XSL templates to be added to the XSLT stylesheet.
    - decimalSeparator: The decimal separator to be used in the output
    - groupingSeparator: The grouping separator to be used in the output
    - udfNamespace: The namespace to be used for user-defined functions
-->
<xsl:stylesheet version="3.0"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:fn="http://www.w3.org/2005/xpath-functions"
  xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
  xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
  xmlns:efext="http://data.europa.eu/p27/eforms-ubl-extensions/1"
  xmlns:efac="http://data.europa.eu/p27/eforms-ubl-extension-aggregate-components/1"
  xmlns:efbc="http://data.europa.eu/p27/eforms-ubl-extension-basic-components/1"
  xmlns:ext="urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2"
  xmlns:efx="http://ted.europa.eu/efx"
  xmlns:map="http://www.w3.org/2005/xpath-functions/map"
  xmlns:${udfNamespace}="http://ted.europa.eu/efx/user-defined-functions" 
  exclude-result-prefixes="efx map ${udfNamespace}">

  <xsl:output method="html" encoding="UTF-8" indent="yes"/>

  <#-- The visualisation language is a run-time parameter passed to the the XSL transformation. -->
  <xsl:param name="LANGUAGE" />

  <#-- 
    The PREFERRED_LANGUAGES variable returns the list of languages that should be used to retrieve labels.
    The first language is the one passed as a run-time parameter to the XSL transformation. 
    The langauges of the notice being visualised are also added to the list, in the order they are defined in the notice.
  -->
  <xsl:variable name="PREFERRED_LANGUAGES" select="(efx:three-letter-language-code($LANGUAGE), /*/cbc:NoticeLanguageCode, for $lang in /*/cac:AdditionalNoticeLanguage/cbc:ID return $lang)" as="xs:string*"/>

  <#-- The translations compile-time parameter contains a sequence of calls to fn:doc(), which will effectivelly load all labels. -->
  <xsl:variable name="labels" select="${translations}"/>

  <#-- The labels are found through an index on their keys. -->
  <#include "../common/label_index.ftl">
  <#include "../common/without_links.ftl">

  <#-- What the calls at the top of a section pass on: no navigation id prefix and offsets 0 (see fragment_definition.ftl). -->
  <xsl:variable name="__navIdPrefix" select="''"/>
  <xsl:variable name="__nestingLevelOffset" select="0"/>
  <xsl:variable name="__headingLevelOffset" select="0"/>

  <#-- Insert the user-defined variable declarations -->
  <#if globals?has_content>
    <#list globals as markup>
      ${markup}
    </#list>
  </#if>

  <#-- Number formatting settings are set by the translator at compile-time. -->
  <xsl:decimal-format decimal-separator="${decimalSeparator}" grouping-separator="${groupingSeparator}" />
  
  <#-- Selects the plural form of a label from a quantity and the display language. -->
  <#include "../common/plural_label_suffix.ftl">

  <xsl:function name="efx:three-letter-language-code" as="xs:string">
    <xsl:param name="two-letter-code" as="xs:string"/>
    <xsl:variable name="language-map">
      <languages>
        <language><c2>en</c2><c3>ENG</c3></language>
        <language><c2>bg</c2><c3>BUL</c3></language>
        <language><c2>cs</c2><c3>CES</c3></language>
        <language><c2>da</c2><c3>DAN</c3></language>
        <language><c2>de</c2><c3>DEU</c3></language>
        <language><c2>el</c2><c3>ELL</c3></language>
        <language><c2>et</c2><c3>EST</c3></language>
        <language><c2>fi</c2><c3>FIN</c3></language>
        <language><c2>fr</c2><c3>FRA</c3></language>
        <language><c2>ga</c2><c3>GLE</c3></language>
        <language><c2>hr</c2><c3>HRV</c3></language>
        <language><c2>hu</c2><c3>HUN</c3></language>
        <language><c2>it</c2><c3>ITA</c3></language>
        <language><c2>lv</c2><c3>LAV</c3></language>
        <language><c2>lt</c2><c3>LIT</c3></language>
        <language><c2>mt</c2><c3>MLT</c3></language>
        <language><c2>nl</c2><c3>NLD</c3></language>
        <language><c2>pl</c2><c3>POL</c3></language>
        <language><c2>pt</c2><c3>POR</c3></language>
        <language><c2>ro</c2><c3>RON</c3></language>
        <language><c2>sk</c2><c3>SLK</c3></language>
        <language><c2>sl</c2><c3>SLV</c3></language>
        <language><c2>es</c2><c3>SPA</c3></language>
        <language><c2>sv</c2><c3>SWE</c3></language>
      </languages>
    </xsl:variable>
    <xsl:sequence select="$language-map//language[c2=$two-letter-code]/c3/text()"/>
  </xsl:function>

  <xsl:function name="efx:preferred-language" as="xs:string*">
    <xsl:param name="ref" as="node()*"/>
    <xsl:sequence select="(for $language in $PREFERRED_LANGUAGES return $ref[./@languageID=$language], $ref)[1]/@languageID"/>
  </xsl:function>

  <xsl:function name="efx:preferred-language-text" as="xs:string*">
    <xsl:param name="ref" as="node()*"/>
    <xsl:sequence select="(for $language in $PREFERRED_LANGUAGES return $ref[./@languageID=$language], $ref)[1]/normalize-space(text())"/>
  </xsl:function>

  <#--
    The header of the notice is rendered first, into a document, also when the view template has no header section.
    The title of the notice in it, when the view template displays one, is the title of the page; the rest of it is
    shown above the tabs. Its variable has a name that starts with "__", which cannot be declared in EFX, so that it
    cannot hide a variable of the view template from the lines displayed after it.
  -->
  <xsl:template match="/">
    <xsl:variable name="__header" as="document-node()">
      <xsl:document>
        ${header}
      </xsl:document>
    </xsl:variable>
    <html>
      <head>
        <xsl:if test="$__header/header/div[@class = 'title']">
          <title><xsl:value-of select="normalize-space($__header/header/div[@class = 'title'])"/></title>
        </xsl:if>
        <style>
          <#include "style.css">
        </style>
      </head>
      <body>
        <xsl:apply-templates select="$__header" mode="header"/>
        <#if summary?has_content>
        <div class="tabs">
          <div class="tab-buttons">
            <div class="button summary-tab">Summary</div>
            <div class="button main-tab active">Main</div>
          </div>
          <div class="tab-content summary-content">
            <div class="summary-inner summary">
              <xsl:variable name="summary">
              <#list summary as markup>
                  ${markup}
              </#list>
              </xsl:variable>
              <xsl:apply-templates select="$summary" mode="summary"/>
            </div>
          </div>
          <div class="tab-content main-content active">
            <xsl:call-template name="main-content"/>
          </div>
        </div>
        <#else>
        <div class="panels">
          <xsl:call-template name="main-content"/>
        </div>
        </#if>
        <script>
          <![CDATA[
          <#include "script.js">
          ]]>
        </script>
      </body>
    </html>
  </xsl:template>

  <#-- Above the tabs, the header shows everything but the title of the notice, which is the title of the page. -->
  <xsl:mode name="header" on-no-match="shallow-copy"/>
  <xsl:template match="header/div[@class = 'title']" mode="header"/>

  <xsl:template name="main-content">
    <#if navigation?has_content>
    <div class="nav">
      <div class="nav-collapse-btn collapse-btn button">&#9776;</div>
      <div class="nav-content navigation">
      <xsl:variable name="navigation">
      <#list navigation as markup>
          ${markup}
      </#list>
      </xsl:variable>
      <xsl:apply-templates select="$navigation" mode="navigation"/>
      </div>
    </div>
    <div class="resizer"></div>
    </#if>
    <#-- The main section is written into a document first, so that the columns of the heading numbers can be measured
         on it, then copied with them (see efx:number-columns). -->
    <xsl:variable name="main" as="document-node()">
      <xsl:document>
      <#list body as markup>
          ${markup}
      </#list>
      </xsl:document>
    </xsl:variable>
    <div class="body main number-columns<#if !navigation?has_content> no-nav</#if>">
      <xsl:apply-templates select="$main/node()" mode="efx:number-columns">
        <xsl:with-param name="columns" select="efx:number-columns($main)" tunnel="yes"/>
      </xsl:apply-templates>
    </div>
  </xsl:template>

  <#--
    The columns of the numbers of the headings in main, as in the PDF and on the TED website. For each heading level,
    the column is as wide as the widest number of the headings of that level, with two spaces after it, so that the
    texts of all the headings of a level, and the lines under them, start at the same place, however long their numbers
    are. The widths are in rem, for the heading sizes of style.css (1.75rem at level 1, 1.5rem at level 2, 1.25rem
    below): in Arial every digit is 0.556 em wide, and a full stop and a space 0.278 em. A little more than the
    computed width keeps a rounding of the browser from making the widest number one hair too wide for its column.
  -->
  <xsl:function name="efx:number-columns" as="map(xs:integer, xs:double)">
    <xsl:param name="main" as="document-node()"/>
    <xsl:variable name="headings" select="$main//section[tokenize(@class) = 'heading']"/>
    <xsl:sequence select="map:merge(
        for $level in distinct-values($headings ! efx:heading-level(.))
        return
          let $numbers := $headings[efx:heading-level(.) = $level]/span[@class = 'line-text']/span[@class = 'number']
          return if (empty($numbers)) then () else map:entry($level,
            round((max($numbers ! efx:number-width(translate(., '&#160; ', ''))) * efx:heading-size($level) + 0.05) * 1000) div 1000))"/>
  </xsl:function>

  <#-- The heading level of a heading of main, from its class heading-N. -->
  <xsl:function name="efx:heading-level" as="xs:integer">
    <xsl:param name="heading" as="element()"/>
    <xsl:sequence select="(tokenize($heading/@class)[matches(., '^heading-[0-9]+$')] ! xs:integer(substring-after(., 'heading-')), 1)[1]"/>
  </xsl:function>

  <#-- The size of a heading of main, in rem, as in style.css. -->
  <xsl:function name="efx:heading-size" as="xs:double">
    <xsl:param name="level" as="xs:integer"/>
    <xsl:sequence select="if ($level = 1) then 1.75 else if ($level = 2) then 1.5 else 1.25"/>
  </xsl:function>

  <#-- The width of a heading number and of the two spaces after it, in em. -->
  <xsl:function name="efx:number-width" as="xs:double">
    <xsl:param name="number" as="xs:string"/>
    <xsl:variable name="digits" select="string-length(replace($number, '[^0-9]', ''))"/>
    <xsl:sequence select="$digits * 0.556 + (string-length($number) - $digits + 2) * 0.278"/>
  </xsl:function>

  <#--
    Main is copied as it is, except that each heading gets the column of its level as the custom property
    --number-column, which style.css uses for its number and for the lines directly under it. Like in the PDF, a heading
    starts at the left edge, whatever it is nested in: a heading nested in a normal or a bulleted line is moved back by
    as much as the lines it is nested in are indented. The indents are those of style.css: under a heading, a normal
    line by the heading's column and a bulleted line by the column and 1.25rem; under a normal line, a normal line by
    1.5rem and a bulleted line by 2.75rem; elsewhere, a bulleted line by 1.25rem.
  -->
  <xsl:mode name="efx:number-columns" on-no-match="shallow-copy"/>

  <xsl:template match="section" mode="efx:number-columns">
    <xsl:param name="columns" as="map(xs:integer, xs:double)" tunnel="yes"/>
    <xsl:param name="offset" as="xs:double" select="0" tunnel="yes"/>
    <xsl:param name="parent-kind" as="xs:string" select="'main'" tunnel="yes"/>
    <xsl:param name="parent-column" as="xs:double" select="0" tunnel="yes"/>
    <xsl:variable name="classes" select="tokenize(@class)"/>
    <xsl:variable name="kind" select="($classes[. = ('heading', 'normal', 'bulleted')], 'normal')[1]"/>
    <xsl:choose>
      <xsl:when test="$kind = 'heading'">
        <xsl:variable name="column" select="($columns(efx:heading-level(.)), 0)[1]"/>
        <xsl:copy>
          <xsl:copy-of select="@*"/>
          <xsl:attribute name="style" select="string-join((
              concat('--number-column: ', $column, 'rem'),
              if ($offset gt 0) then concat('margin-left: -', round($offset * 1000) div 1000, 'rem') else (),
              if ($parent-kind = ('normal', 'bulleted')) then 'padding-left: 0' else ()), '; ')"/>
          <xsl:apply-templates mode="efx:number-columns">
            <xsl:with-param name="offset" select="0" tunnel="yes"/>
            <xsl:with-param name="parent-kind" select="'heading'" tunnel="yes"/>
            <xsl:with-param name="parent-column" select="$column" tunnel="yes"/>
          </xsl:apply-templates>
        </xsl:copy>
      </xsl:when>
      <xsl:otherwise>
        <xsl:variable name="indent" select="
            if ($kind = 'bulleted') then
              (if ($parent-kind = 'heading') then $parent-column + 1.25 else if ($parent-kind = 'normal') then 2.75 else 1.25)
            else
              (if ($parent-kind = 'heading') then $parent-column else if ($parent-kind = 'normal') then 1.5 else 0)"/>
        <xsl:copy>
          <xsl:copy-of select="@*"/>
          <xsl:apply-templates mode="efx:number-columns">
            <xsl:with-param name="offset" select="$offset + $indent" tunnel="yes"/>
            <xsl:with-param name="parent-kind" select="$kind" tunnel="yes"/>
          </xsl:apply-templates>
        </xsl:copy>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:template>

  <#if summary?has_content || navigation?has_content>
  <#include "../common/section_roles.ftl">
  </#if>

  <#-- The templates are called by the markup inserted in the body above. -->
  <#list templates as template>
    ${template}
  </#list>
</xsl:stylesheet>