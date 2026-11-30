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
  xmlns:${udfNamespace}="http://ted.europa.eu/efx/user-defined-functions" 
  exclude-result-prefixes="efx ${udfNamespace}">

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
    <div class="body main<#if !navigation?has_content> no-nav</#if>">
    <#list body as markup>
        ${markup}
    </#list>
    </div>
  </xsl:template>

  <#if summary?has_content || navigation?has_content>
  <#include "../common/section_roles.ftl">
  </#if>

  <#-- The templates are called by the markup inserted in the body above. -->
  <#list templates as template>
    ${template}
  </#list>
</xsl:stylesheet>