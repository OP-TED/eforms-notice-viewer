<#--
    FreeMarkerTemplate.OUTPUT_FILE_PDF

    Writes the XSL transformation that prints a notice as XSL-FO, for Apache FOP. It works in two passes:
    1. The sections of the view template write their lines in a small layout vocabulary of their own (see
       fragment_definition.ftl and header.ftl), each section into a document of its own.
    2. The templates at the end of this file lay these lines out on A4 pages. Here a line is known with everything
       around it: the lines nested in it, the heading it is under, and the lines that follow it.

    The PDF has, in this order: the title block (from the header section), the link to the notice on the TED website
    (for a published notice), the summary (from the summary section), the table of contents (from the navigation
    section, or from the headings of the notice when the view template has no navigation section), then the notice
    (from the main section). The bookmarks of the PDF are the entries of the table of contents. The summary and the
    table of contents can be left out with the run-time parameters SHOW_SUMMARY and SHOW_TOC.

    What a line displays is printed in full: nothing is shortened, and a caption is printed also when its content is
    empty. Only the running header at the top of the pages shortens what it repeats, because it repeats text that the
    pages also show in full.

    The sizes of the text are those of the HTML page (html/style.css), which come from the TED design system, converted
    from CSS pixels to points (16px = 12pt): the text of the notice is 12pt, within the 12 to 14 points that the
    Publications Office asks for the body of documents (Accessible publishing, "Fonts, sizes and colours"); the
    headings 21, 18 and 15pt; the heading of the title block 24pt; the facts of the title block 9.75pt; the footer
    10.5pt (the design system's small text); the smallest text, captions of facts and running header, 9pt. The lines are closer than on the page, as usual in print:
    1.35 times the size of the text (the HTML page has 1.62), with 3pt between two lines of the notice.

    Available variables:
    - translations: The available translations
    - globals: A list of variable and function declarations already rendered in XSLT.
    - header: The header of the notice (see header.ftl), or nothing when the view template has no header section.
    - summary: The lines of the summary section, or an empty list.
    - navigation: The lines of the navigation section, or an empty list.
    - body: The lines of the main section.
    - templates: A list of XSL templates to be added to the XSLT stylesheet.
    - decimalSeparator: The decimal separator to be used in the output
    - groupingSeparator: The grouping separator to be used in the output
    - udfNamespace: The namespace to be used for user-defined functions
-->
<xsl:stylesheet version="3.0"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:fn="http://www.w3.org/2005/xpath-functions"
  xmlns:map="http://www.w3.org/2005/xpath-functions/map"
  xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
  xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
  xmlns:efext="http://data.europa.eu/p27/eforms-ubl-extensions/1"
  xmlns:efac="http://data.europa.eu/p27/eforms-ubl-extension-aggregate-components/1"
  xmlns:efbc="http://data.europa.eu/p27/eforms-ubl-extension-basic-components/1"
  xmlns:ext="urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2"
  xmlns:efx="http://ted.europa.eu/efx"
  xmlns:${udfNamespace}="http://ted.europa.eu/efx/user-defined-functions"
  xmlns:fo="http://www.w3.org/1999/XSL/Format"
  xmlns:l="http://ted.europa.eu/efx/layout"
  exclude-result-prefixes="xs fn map cbc cac efext efac efbc ext efx l ${udfNamespace}">

  <xsl:output method="xml" encoding="UTF-8" indent="no"/>

  <#-- The visualisation language is a run-time parameter passed to the the XSL transformation. -->
  <xsl:param name="LANGUAGE" />

  <#-- Whether the PDF shows the summary and the table of contents, both by default. -->
  <xsl:param name="SHOW_SUMMARY" as="xs:boolean" select="true()"/>
  <xsl:param name="SHOW_TOC" as="xs:boolean" select="true()"/>

  <#-- Whether a word can be broken after any character (see efx:breakable). The PDF generator sets it when a first
       layout of the notice did not fit on its pages, and lays the notice out again. -->
  <xsl:param name="BREAK_ANYWHERE" as="xs:boolean" select="false()"/>

  <#--
    How many characters of the heading of the notice and of the current section the running header repeats, at most.
    Its band has room for two lines of each. When the notice is laid out again with BREAK_ANYWHERE, they are cut to
    what surely fits on two lines, even when every character is as wide as the widest one of the fonts (1.874 em, in
    DejaVu Sans), so that the running header can never stop the PDF: at 9pt, 17 characters a line in the column of the
    heading (3/5 of 174mm) and 11 in the column of the section (2/5).
  -->
  <xsl:variable name="efx:running-heading-length" as="xs:integer" select="if ($BREAK_ANYWHERE) then 34 else 90"/>
  <xsl:variable name="efx:running-section-length" as="xs:integer" select="if ($BREAK_ANYWHERE) then 22 else 60"/>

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
    Pass 1: the sections are rendered against the notice, each into a document. Their variables have names that start
    with "__", which cannot be declared in EFX, so that they cannot hide a variable of the view template.
  -->
  <xsl:template match="/">
    <xsl:variable name="__header" as="document-node()">
      <xsl:document>
        ${header}
      </xsl:document>
    </xsl:variable>
    <xsl:variable name="__summary" as="document-node()">
      <xsl:document>
        <#list summary as markup>
          ${markup}
        </#list>
      </xsl:document>
    </xsl:variable>
    <xsl:variable name="__navigation" as="document-node()">
      <xsl:document>
        <#list navigation as markup>
          ${markup}
        </#list>
      </xsl:document>
    </xsl:variable>
    <xsl:variable name="__body" as="document-node()">
      <xsl:document>
        <#list body as markup>
          ${markup}
        </#list>
      </xsl:document>
    </xsl:variable>
    <xsl:call-template name="efx:pdf">
      <xsl:with-param name="publication-number" select="string(/*/ext:UBLExtensions/ext:UBLExtension/ext:ExtensionContent/efext:EformsExtension/efac:Publication/efbc:NoticePublicationID[@schemeName = 'ojs-notice-id'])"/>
      <xsl:with-param name="header" select="$__header"/>
      <xsl:with-param name="summary" select="$__summary"/>
      <xsl:with-param name="navigation" select="$__navigation"/>
      <xsl:with-param name="has-navigation" select="${navigation?has_content?c}()"/>
      <xsl:with-param name="body" select="$__body"/>
    </xsl:call-template>
  </xsl:template>

  <#--
    Pass 2: the layout. Everything below works on the documents of pass 1 only.
  -->

  <#-- The lines of the main section, by the id that the navigation entries link to. -->
  <xsl:key name="efx:line-id" match="l:line[@id]" use="@id"/>

  <#--
    The PDF: A4 pages, the first one with the title block and without the running header, the others with it; the
    same footer on every page.
  -->
  <xsl:template name="efx:pdf">
    <xsl:param name="publication-number" as="xs:string"/>
    <xsl:param name="header" as="document-node()"/>
    <xsl:param name="summary" as="document-node()"/>
    <xsl:param name="navigation" as="document-node()"/>
    <xsl:param name="has-navigation" as="xs:boolean"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:variable name="title" select="(efx:part-text($header, 'TITLE')[. != ''], efx:part-text($header, 'HEADING'))[1]"/>
    <xsl:variable name="entries" select="efx:toc-entries(if ($has-navigation) then $navigation else (), $body)"/>
    <#-- With a title block, its heading is the heading of level 1 of the document, and the headings of the notice start
         at level 2; without it, they start at level 1. -->
    <xsl:variable name="title-block" select="efx:has-title-block($header)"/>
    <xsl:variable name="show-summary" select="$SHOW_SUMMARY and exists($summary/l:line[efx:displays(.)])"/>
    <xsl:variable name="show-toc" select="$SHOW_TOC and exists($entries)"/>
    <#-- A notice published in the Official Journal has a link to its page on the TED website, as the PDFs of the TED
         website have: the address is that of the page in the display language, with the publication number without
         its leading zeros. The text of the link is a label: without it, there is no link. -->
    <xsl:variable name="ted-link" as="xs:string?"
        select="if (normalize-space($publication-number) != '' and exists(efx:label('auxiliary|text|notice-on-ted')))
            then concat('https://ted.europa.eu/', encode-for-uri(lower-case($LANGUAGE)), '/notice/-/detail/',
                encode-for-uri(replace(normalize-space($publication-number), '^0+', '')))
            else ()"/>
    <fo:root font-family="Liberation Sans, DejaVu Sans" font-size="12pt" line-height="1.35" color="#333333"
        xml:lang="{$LANGUAGE}" hyphenate="false">
      <fo:layout-master-set>
        <fo:simple-page-master master-name="first" page-height="297mm" page-width="210mm"
            margin-top="14mm" margin-bottom="10mm" margin-left="18mm" margin-right="18mm">
          <fo:region-body margin-bottom="16mm"/>
          <fo:region-after region-name="footer" extent="12mm"/>
        </fo:simple-page-master>
        <fo:simple-page-master master-name="rest" page-height="297mm" page-width="210mm"
            margin-top="10mm" margin-bottom="10mm" margin-left="18mm" margin-right="18mm">
          <fo:region-body margin-top="14mm" margin-bottom="16mm"/>
          <fo:region-before region-name="header" extent="12mm"/>
          <fo:region-after region-name="footer" extent="12mm"/>
        </fo:simple-page-master>
        <fo:page-sequence-master master-name="notice">
          <fo:repeatable-page-master-alternatives>
            <fo:conditional-page-master-reference master-reference="first" page-position="first"/>
            <fo:conditional-page-master-reference master-reference="rest" page-position="rest"/>
          </fo:repeatable-page-master-alternatives>
        </fo:page-sequence-master>
      </fo:layout-master-set>

      <#-- The title of the PDF, for its document properties (PDF/A asks for a title as a language alternative). -->
      <xsl:if test="$title != ''">
        <fo:declarations>
          <x:xmpmeta xmlns:x="adobe:ns:meta/">
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>
                  <rdf:Alt><rdf:li xml:lang="x-default"><xsl:value-of select="$title"/></rdf:li></rdf:Alt>
                </dc:title>
              </rdf:Description>
            </rdf:RDF>
          </x:xmpmeta>
        </fo:declarations>
      </xsl:if>

      <#-- The bookmarks: the summary and the table of contents first, by their titles (a part without title has no
           bookmark), then the entries of the table of contents. -->
      <xsl:variable name="part-bookmarks" as="element(fo:bookmark)*">
        <xsl:if test="$show-summary and exists(efx:label('auxiliary|text|summary'))">
          <fo:bookmark internal-destination="__summary">
            <fo:bookmark-title><xsl:value-of select="efx:label('auxiliary|text|summary')"/></fo:bookmark-title>
          </fo:bookmark>
        </xsl:if>
        <xsl:if test="$show-toc and exists(efx:label('auxiliary|text|table-of-contents'))">
          <fo:bookmark internal-destination="__toc">
            <fo:bookmark-title><xsl:value-of select="efx:label('auxiliary|text|table-of-contents')"/></fo:bookmark-title>
          </fo:bookmark>
        </xsl:if>
      </xsl:variable>
      <xsl:if test="exists(($part-bookmarks, $entries))">
        <fo:bookmark-tree>
          <xsl:sequence select="$part-bookmarks"/>
          <xsl:apply-templates select="$entries[empty(efx:parent-entry(., $body))]" mode="bookmark">
            <xsl:with-param name="body" select="$body" tunnel="yes"/>
          </xsl:apply-templates>
        </fo:bookmark-tree>
      </xsl:if>

      <fo:page-sequence master-reference="notice">
        <#-- From the second page: the heading of the notice, and the section of level 1 that the page is in. Both are
             shortened to fit on the band (see efx:running-heading-length): the pages show them in full. -->
        <fo:static-content flow-name="header" role="artifact">
          <fo:table table-layout="fixed" width="100%" font-size="9pt" line-height="1.3" color="#666666"
              border-bottom="0.5pt solid #d8d8d8">
            <fo:table-column column-width="proportional-column-width(3)"/>
            <fo:table-column column-width="proportional-column-width(2)"/>
            <fo:table-body>
              <fo:table-row>
                <fo:table-cell padding-bottom="2pt"><fo:block><xsl:value-of select="efx:breakable(efx:shorten(efx:part-text($header, 'HEADING'), $efx:running-heading-length))"/></fo:block></fo:table-cell>
                <fo:table-cell padding-bottom="2pt"><fo:block text-align="end">
                  <fo:retrieve-marker retrieve-class-name="section" retrieve-position="first-including-carryover"
                      retrieve-boundary="page-sequence"/>
                </fo:block></fo:table-cell>
              </fo:table-row>
            </fo:table-body>
          </fo:table>
        </fo:static-content>
        <#-- On every page: the publication number, the OJ S issue and the publication date as the header section
             displays them, and the page number out of the number of pages. -->
        <fo:static-content flow-name="footer" role="artifact">
          <fo:table table-layout="fixed" width="100%" font-size="10.5pt" line-height="1.3" color="#333333"
              border-top="0.5pt solid #d8d8d8">
            <fo:table-column column-width="proportional-column-width(4)"/>
            <fo:table-column column-width="proportional-column-width(1)"/>
            <fo:table-body>
              <fo:table-row>
                <fo:table-cell padding-top="3pt"><fo:block>
                  <xsl:value-of select="string-join(('PUBLICATION-NUMBER', 'OJ-ISSUE', 'PUBLICATION-DATE') ! efx:part-text($header, .)[. != ''], '  ·  ')"/>
                </fo:block></fo:table-cell>
                <fo:table-cell padding-top="3pt"><fo:block text-align="end"><fo:page-number/> / <fo:page-number-citation ref-id="__end"/></fo:block></fo:table-cell>
              </fo:table-row>
            </fo:table-body>
          </fo:table>
        </fo:static-content>
        <fo:flow flow-name="xsl-region-body">
          <xsl:apply-templates select="$header/l:header[$title-block]" mode="title-block">
            <xsl:with-param name="space-after" select="if (exists($ted-link)) then '6pt' else '18pt'"/>
            <xsl:with-param name="body" select="$body" tunnel="yes"/>
          </xsl:apply-templates>
          <#-- The link to the notice on the TED website, just below the title block, on the right. -->
          <xsl:if test="exists($ted-link)">
            <fo:block text-align="end" font-size="10.5pt" line-height="1.3" space-after="18pt"
                keep-with-previous.within-page="always">
              <fo:basic-link external-destination="url('{$ted-link}')" color="#0e47cb" text-decoration="underline">
                <xsl:value-of select="efx:breakable(efx:label('auxiliary|text|notice-on-ted'))"/>
              </fo:basic-link>
            </fo:block>
          </xsl:if>
          <#-- The summary, the table of contents and the notice are parts of their own: each one after another part
               starts on a new page. The summary and the table of contents have a title, from the labels, when the
               labels have one; the bookmarks point to them by the ids __summary and __toc. -->
          <xsl:if test="$show-summary">
            <fo:block id="__summary">
              <xsl:call-template name="efx:part-title">
                <xsl:with-param name="key" select="'auxiliary|text|summary'"/>
                <xsl:with-param name="title-block" select="$title-block"/>
              </xsl:call-template>
              <xsl:apply-templates select="$summary/l:line" mode="pdf">
                <xsl:with-param name="heading-offset" tunnel="yes"
                    select="(if ($title-block) then 1 else 0) + (if (exists(efx:label('auxiliary|text|summary'))) then 1 else 0)"/>
                <xsl:with-param name="target" select="false()" tunnel="yes"/>
                <xsl:with-param name="compact" select="true()" tunnel="yes"/>
                <xsl:with-param name="body" select="$body" tunnel="yes"/>
              </xsl:apply-templates>
            </fo:block>
          </xsl:if>
          <xsl:if test="$show-toc">
            <fo:block id="__toc">
              <xsl:if test="$show-summary"><xsl:attribute name="break-before">page</xsl:attribute></xsl:if>
              <xsl:call-template name="efx:part-title">
                <xsl:with-param name="key" select="'auxiliary|text|table-of-contents'"/>
                <xsl:with-param name="title-block" select="$title-block"/>
              </xsl:call-template>
              <xsl:apply-templates select="$entries" mode="toc">
                <xsl:with-param name="body" select="$body" tunnel="yes"/>
              </xsl:apply-templates>
            </fo:block>
          </xsl:if>
          <fo:block>
            <xsl:if test="($show-summary or $show-toc) and exists($body/l:line[efx:displays(.)])">
              <xsl:attribute name="break-before">page</xsl:attribute>
            </xsl:if>
            <xsl:apply-templates select="$body/l:line" mode="pdf">
              <xsl:with-param name="number-columns" select="efx:number-columns($body)" tunnel="yes"/>
              <xsl:with-param name="heading-offset" select="if ($title-block) then 1 else 0" tunnel="yes"/>
              <xsl:with-param name="target" select="true()" tunnel="yes"/>
              <xsl:with-param name="compact" select="false()" tunnel="yes"/>
              <xsl:with-param name="body" select="$body" tunnel="yes"/>
            </xsl:apply-templates>
          </fo:block>
          <fo:block id="__end"/>
        </fo:flow>
      </fo:page-sequence>
    </fo:root>
  </xsl:template>

  <#-- A label in the display language (or in a language of the notice), or nothing when the labels lack it. -->
  <xsl:function name="efx:label" as="xs:string?">
    <xsl:param name="key" as="xs:string"/>
    <xsl:sequence select="($labels/key('efx:label', $key)/string())[1]"/>
  </xsl:function>

  <#-- The title of the summary or of the table of contents, styled as a heading of level 1 of the notice. A part
       whose label is missing has no title: the key of the label is not printed. -->
  <xsl:template name="efx:part-title">
    <xsl:param name="key" as="xs:string"/>
    <xsl:param name="title-block" as="xs:boolean"/>
    <xsl:variable name="title" select="efx:label($key)"/>
    <xsl:if test="exists($title)">
      <fo:block role="H{if ($title-block) then 2 else 1}" font-weight="bold" font-size="21pt" line-height="1.15"
          space-after="6pt" border-bottom="0.75pt solid #d8d8d8" padding-bottom="4pt"
          keep-with-next.within-page="always">
        <xsl:value-of select="efx:breakable($title)"/>
      </fo:block>
    </xsl:if>
  </xsl:template>

  <#-- The lines of a part of the header: those that display something. -->
  <xsl:function name="efx:part-lines" as="element(l:line)*">
    <xsl:param name="header" as="document-node()"/>
    <xsl:param name="name" as="xs:string"/>
    <xsl:sequence select="$header/l:header/l:part[@name = $name]/l:line[efx:displays(.)]"/>
  </xsl:function>

  <#-- What a part of the header displays, as plain text: the values of its lines, separated by commas. It is used
       where only text can go (the document properties, the running header and the footer). -->
  <xsl:function name="efx:part-text" as="xs:string">
    <xsl:param name="header" as="document-node()"/>
    <xsl:param name="name" as="xs:string"/>
    <xsl:sequence select="string-join((efx:part-lines($header, $name) ! efx:text(efx:value(.)))[. != ''], ', ')"/>
  </xsl:function>

  <#-- What a part of the header displays, as it displays it (with its links and line breaks): the values of its lines,
       separated by commas. -->
  <xsl:template name="efx:part">
    <xsl:param name="header" as="document-node()"/>
    <xsl:param name="name" as="xs:string"/>
    <xsl:for-each select="efx:part-lines($header, $name)[efx:text(efx:value(.)) != '']">
      <xsl:if test="position() gt 1">, </xsl:if>
      <xsl:apply-templates select="efx:value(.)" mode="inline"/>
    </xsl:for-each>
  </xsl:template>

  <#-- The value of a line: the content after its caption, or all its text when it has no caption. -->
  <xsl:function name="efx:value" as="node()*">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:sequence select="if ($line/l:text/l:caption) then $line/l:text/l:content/node() else $line/l:text/node()"/>
  </xsl:function>

  <#-- Nodes of a line as plain text, with its spaces normalised; a line break becomes a space. -->
  <xsl:function name="efx:text" as="xs:string">
    <xsl:param name="nodes" as="node()*"/>
    <xsl:sequence select="normalize-space(string-join($nodes/descendant-or-self::node()[self::text() or self::l:br]
        ! (if (self::l:br) then ' ' else string(.))))"/>
  </xsl:function>

  <#-- Whether a line displays something: its own text (a caption counts, also when its content is empty), or a line
       nested in it that does. A line that displays nothing at all is not printed. -->
  <xsl:function name="efx:displays" as="xs:boolean">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:sequence select="exists($line//l:text[normalize-space(.) != ''])"/>
  </xsl:function>

  <#-- A text cut to a maximum length, with an ellipsis at the end when it is cut. -->
  <xsl:function name="efx:shorten" as="xs:string">
    <xsl:param name="text" as="xs:string"/>
    <xsl:param name="length" as="xs:integer"/>
    <xsl:sequence select="if (string-length($text) le $length) then $text else concat(normalize-space(substring($text, 1, $length - 1)), '…')"/>
  </xsl:function>

  <#--
    The title block, on the first page, on a grey band as the design system's page header, laid out for print as on
    the TED website: the first row of facts (the main nature of the contract on the left, the main classification on
    the right), the heading, the subheading, the other lines of the header section, and the second row of facts (the
    OJ S issue and the publication date, spread across the band). In the first row, the facts show their values only;
    in the second row, each fact has its caption above its value: a PDF has no tooltip to show it. The view template
    declares every part of the header, and the HTML page shows them all; the PDF leaves out the country, the form
    type and the notice type, which the TED website shows in its heading or not at all, and prints the publication
    number in the footer of every page instead of in a row. There is a title block only when the header section displays
    something that it prints: the title of the notice is only a document property.
  -->
  <#-- The parts that the title block prints with their values only, and those it prints with their captions too. -->
  <xsl:variable name="efx:value-parts" as="xs:string*" select="('HEADING', 'SUBHEADING', 'MAIN-NATURE',
      'MAIN-CLASSIFICATION')"/>
  <xsl:variable name="efx:fact-parts" as="xs:string*" select="('OJ-ISSUE', 'PUBLICATION-DATE')"/>

  <xsl:function name="efx:has-title-block" as="xs:boolean">
    <xsl:param name="header" as="document-node()"/>
    <xsl:sequence select="(some $name in $efx:value-parts satisfies efx:part-text($header, $name) != '')
        or exists($header/l:header/l:part[@name = $efx:fact-parts]/l:line[efx:displays(.)])
        or exists($header/l:header/l:lines/l:line[efx:displays(.)])"/>
  </xsl:function>

  <xsl:template match="l:header" mode="title-block">
    <xsl:param name="space-after" as="xs:string" select="'18pt'"/>
    <xsl:variable name="header" select="root(.)"/>
    <#-- The first row shows values only: a fact whose value is empty is left out. -->
    <xsl:variable name="start" select="('MAIN-NATURE')[efx:part-text($header, .) != '']"/>
    <xsl:variable name="end" select="('MAIN-CLASSIFICATION')[efx:part-text($header, .) != '']"/>
    <xsl:variable name="bottom" select="$efx:fact-parts[exists(efx:part-lines($header, .))]"/>
    <fo:block space-after="{$space-after}" background-color="#f5f5f5" padding="12pt 18pt 18pt 18pt">
      <xsl:if test="exists(($start, $end))">
        <fo:table table-layout="fixed" width="100%" font-size="9.75pt" line-height="1.3" letter-spacing="0.3pt" color="#666666"
            text-transform="uppercase" space-after="6pt">
          <fo:table-column column-width="proportional-column-width(1)"/>
          <fo:table-column column-width="proportional-column-width(1)"/>
          <fo:table-body>
            <fo:table-row>
              <fo:table-cell padding-end="9pt"><fo:block><xsl:call-template name="efx:facts"><xsl:with-param name="names" select="$start"/></xsl:call-template></fo:block></fo:table-cell>
              <fo:table-cell padding-start="9pt"><fo:block text-align="end"><xsl:call-template name="efx:facts"><xsl:with-param name="names" select="$end"/></xsl:call-template></fo:block></fo:table-cell>
            </fo:table-row>
          </fo:table-body>
        </fo:table>
      </xsl:if>
      <xsl:if test="efx:part-text($header, 'HEADING') != ''">
        <fo:block font-size="24pt" font-weight="bold" line-height="1.15" role="H1" keep-with-next.within-page="always">
          <xsl:call-template name="efx:part"><xsl:with-param name="header" select="$header"/><xsl:with-param name="name" select="'HEADING'"/></xsl:call-template>
        </fo:block>
      </xsl:if>
      <xsl:if test="efx:part-text($header, 'SUBHEADING') != ''">
        <fo:block font-size="12pt" space-before="6pt">
          <xsl:call-template name="efx:part"><xsl:with-param name="header" select="$header"/><xsl:with-param name="name" select="'SUBHEADING'"/></xsl:call-template>
        </fo:block>
      </xsl:if>
      <xsl:if test="l:lines/l:line[efx:displays(.)]">
        <fo:block font-size="10.5pt" space-before="6pt">
          <xsl:apply-templates select="l:lines/l:line" mode="header-line"/>
        </fo:block>
      </xsl:if>
      <xsl:if test="exists($bottom)">
        <xsl:call-template name="efx:bottom-facts">
          <xsl:with-param name="names" select="$bottom"/>
        </xsl:call-template>
      </xsl:if>
    </fo:block>
  </xsl:template>

  <#--
    The second row of facts: a table of two rows, the captions over the values, so that the values stay on one line
    also when a caption wraps; the captions are aligned to the bottom of their row, on their values. The facts share
    the width of the band equally: the first one is aligned to the left, the last one to the right, and one between
    them is centred.
  -->
  <xsl:template name="efx:bottom-facts">
    <xsl:param name="names" as="xs:string*"/>
    <xsl:variable name="header" select="root(.)"/>
    <fo:table table-layout="fixed" width="100%" space-before="9pt">
      <xsl:for-each select="$names"><fo:table-column column-width="proportional-column-width(1)"/></xsl:for-each>
      <fo:table-body>
        <xsl:if test="some $name in $names satisfies efx:part-caption($header, $name) != ''">
          <fo:table-row>
            <xsl:for-each select="$names">
              <fo:table-cell display-align="after">
                <xsl:call-template name="efx:fact-padding"/>
                <fo:block font-size="9pt" line-height="1.3" color="#767676" text-align="{efx:fact-align(position(), last())}">
                  <xsl:value-of select="efx:breakable(efx:part-caption($header, .))"/>
                </fo:block>
              </fo:table-cell>
            </xsl:for-each>
          </fo:table-row>
        </xsl:if>
        <fo:table-row>
          <xsl:for-each select="$names">
            <fo:table-cell>
              <xsl:call-template name="efx:fact-padding"/>
              <fo:block font-size="9.75pt" line-height="1.3" letter-spacing="0.3pt" text-transform="uppercase" color="#333333"
                  text-align="{efx:fact-align(position(), last())}">
                <xsl:call-template name="efx:part"><xsl:with-param name="header" select="$header"/><xsl:with-param name="name" select="."/></xsl:call-template>
              </fo:block>
            </fo:table-cell>
          </xsl:for-each>
        </fo:table-row>
      </fo:table-body>
    </fo:table>
  </xsl:template>

  <#-- A gap of 18pt between two facts of the second row, half on each side. -->
  <xsl:template name="efx:fact-padding">
    <xsl:if test="position() gt 1"><xsl:attribute name="padding-start">9pt</xsl:attribute></xsl:if>
    <xsl:if test="position() lt last()"><xsl:attribute name="padding-end">9pt</xsl:attribute></xsl:if>
  </xsl:template>

  <#-- How a fact of the second row is aligned: the first one to the left, the last one to the right (unless it is the
       only one), the others centred. -->
  <xsl:function name="efx:fact-align" as="xs:string">
    <xsl:param name="position" as="xs:integer"/>
    <xsl:param name="last" as="xs:integer"/>
    <xsl:sequence select="if ($position = 1) then 'start' else if ($position = $last) then 'end' else 'center'"/>
  </xsl:function>

  <#-- The caption of a part of the header: the caption of its first line, or an empty string. -->
  <xsl:function name="efx:part-caption" as="xs:string">
    <xsl:param name="header" as="document-node()"/>
    <xsl:param name="name" as="xs:string"/>
    <xsl:sequence select="efx:text(efx:part-lines($header, $name)[1]/l:text/l:caption)"/>
  </xsl:function>

  <#-- Facts of the title block side by side, separated by a dot. -->
  <xsl:template name="efx:facts">
    <xsl:param name="names" as="xs:string*"/>
    <xsl:variable name="header" select="root(.)"/>
    <xsl:for-each select="$names">
      <xsl:if test="position() gt 1">&#160; · &#160;</xsl:if>
      <xsl:call-template name="efx:part"><xsl:with-param name="header" select="$header"/><xsl:with-param name="name" select="."/></xsl:call-template>
    </xsl:for-each>
  </xsl:template>

  <#-- A line of the header section: "caption: content", the caption in grey; a nested line indented under it. -->
  <xsl:template match="l:line[efx:displays(.)]" mode="header-line">
    <fo:block margin-left="{count(ancestor::l:line) * 18}pt">
      <xsl:if test="l:text/l:caption">
        <fo:inline color="#666666"><xsl:apply-templates select="l:text/l:caption/node()" mode="inline"/>: </fo:inline>
      </xsl:if>
      <xsl:apply-templates select="efx:value(.)" mode="inline"/>
    </fo:block>
    <xsl:apply-templates select="l:line" mode="header-line"/>
  </xsl:template>
  <xsl:template match="l:line" mode="header-line"/>

  <#--
    The lines of the summary and of the notice. A line that displays nothing is left out.

    A heading of the notice is bold, 21pt at heading level 1 with a rule under it, 18pt at level 2 and 15pt below, its
    number in grey before it. A heading of the summary is smaller: bold, 13.5pt (tunnel parameter "compact"). A heading
    never ends a page: it stays on the same page as the first line that follows it. A heading at level 1 of the notice
    is also the section named at the top of the pages it covers.

    The tagged structure of the PDF counts the heading levels from the title block and from the title of the summary
    (tunnel parameter "heading-offset"): a heading of level 1 under one of them is tagged H2.

    In the notice (the main section), a line is the target of the navigation entry with the same id, and every heading
    can be the target of a bookmark; in the summary, nothing links to a line (tunnel parameter "target").
  -->
  <xsl:template match="l:line" mode="pdf"/>

  <xsl:template match="l:line[@style = 'heading'][efx:displays(.)]" mode="pdf">
    <xsl:param name="heading-offset" as="xs:integer" tunnel="yes"/>
    <xsl:param name="target" as="xs:boolean" tunnel="yes"/>
    <xsl:param name="compact" as="xs:boolean" tunnel="yes"/>
    <xsl:param name="number-columns" as="map(xs:integer, xs:double)" tunnel="yes" select="map{}"/>
    <xsl:variable name="level" select="efx:heading-level(.)"/>
    <#-- In the notice, the number of every heading is in the column of the numbers of its level, at the left edge, and
         the text of the heading and the lines under it start after that column (see efx:number-columns). Both are set
         with start-indent, which counts from the left edge of the page's body whatever the heading is nested in. -->
    <fo:block>
      <xsl:if test="$target"><xsl:attribute name="id" select="efx:target-id(.)"/></xsl:if>
      <xsl:if test="$level = 1 and $target">
        <fo:marker marker-class-name="section"><xsl:value-of select="efx:breakable(efx:shorten(efx:heading-text(.), $efx:running-section-length))"/></fo:marker>
      </xsl:if>
      <xsl:choose>
        <xsl:when test="$compact">
          <fo:block role="H{min(($level + $heading-offset, 6))}" font-weight="bold" keep-with-next.within-page="always"
              font-size="13.5pt" line-height="1.3" space-before="{if ($level = 1) then '12pt' else '8pt'}" space-after="3pt">
            <xsl:if test="@number">
              <fo:inline color="#666666" font-weight="normal"><xsl:value-of select="@number"/></fo:inline>
              <xsl:text>&#160;&#160;</xsl:text>
            </xsl:if>
            <xsl:apply-templates select="l:text/node()" mode="inline"/>
          </fo:block>
          <xsl:apply-templates select="l:line" mode="pdf"/>
        </xsl:when>
        <xsl:otherwise>
          <xsl:variable name="column" select="($number-columns($level), 0)[1]"/>
          <xsl:variable name="size" select="efx:heading-size($level)"/>
          <#-- The number in its column at the left edge (start-indent 0, whatever the heading is nested in), aligned to
               the right, and the text of the heading after it. -->
          <fo:list-block start-indent="0pt" provisional-distance-between-starts="{$column}pt"
              provisional-label-separation="{round(2 * 0.278 * $size * 100) div 100}pt" keep-with-next.within-page="always"
              space-before="{if ($level = 1) then '36pt' else '24pt'}" space-after="6pt">
            <xsl:if test="$level = 1">
              <xsl:attribute name="border-bottom">0.75pt solid #d8d8d8</xsl:attribute>
              <xsl:attribute name="padding-bottom">3pt</xsl:attribute>
            </xsl:if>
            <fo:list-item>
              <fo:list-item-label end-indent="label-end()">
                <fo:block text-align="end" font-size="{$size}pt" line-height="1.15" color="#666666">
                  <xsl:value-of select="efx:breakable(string(@number))"/>
                </fo:block>
              </fo:list-item-label>
              <fo:list-item-body start-indent="body-start()">
                <fo:block role="H{min(($level + $heading-offset, 6))}" font-weight="bold" font-size="{$size}pt"
                    line-height="1.15" keep-with-next.within-page="always">
                  <xsl:apply-templates select="l:text/node()" mode="inline"/>
                </fo:block>
              </fo:list-item-body>
            </fo:list-item>
          </fo:list-block>
          <#-- The lines under the heading start where its text starts. -->
          <fo:block start-indent="{$column}pt">
            <xsl:apply-templates select="l:line" mode="pdf">
              <xsl:with-param name="content-start" select="$column" tunnel="yes"/>
            </xsl:apply-templates>
          </fo:block>
        </xsl:otherwise>
      </xsl:choose>
    </fo:block>
  </xsl:template>

  <#-- The size of a heading of the notice, in points. -->
  <xsl:function name="efx:heading-size" as="xs:double">
    <xsl:param name="level" as="xs:integer"/>
    <xsl:sequence select="if ($level = 1) then 21 else if ($level = 2) then 18 else 15"/>
  </xsl:function>

  <#--
    The column of the numbers of the headings of each level, as the TED website has: as wide as the widest number of
    the headings of that level in the notice, with its two spaces, so that the texts of all the headings of a level,
    and the lines under them, start at the same place, however long their numbers are. One point more than the
    computed width keeps a rounding of FOP from making the widest number one hair too wide for its column.
  -->
  <xsl:function name="efx:number-columns" as="map(xs:integer, xs:double)">
    <xsl:param name="body" as="document-node()"/>
    <xsl:variable name="headings" select="$body//l:line[@style = 'heading']"/>
    <xsl:sequence select="map:merge(
        for $level in distinct-values($headings ! efx:heading-level(.))
        return map:entry($level, max($headings[efx:heading-level(.) = $level] ! efx:number-width(., $level)) + 1))"/>
  </xsl:function>

  <xsl:function name="efx:heading-level" as="xs:integer">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:sequence select="xs:integer(($line/@heading, 1)[1])"/>
  </xsl:function>

  <#--
    The width of the number of a heading and of the two no-break spaces after it, in points: where the text of the
    heading starts. In Liberation Sans every digit is 0.556 em wide, and a full stop and a space 0.278 em, so the width
    is exact. A heading without number has none.
  -->
  <xsl:function name="efx:number-width" as="xs:double">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:param name="level" as="xs:integer"/>
    <xsl:variable name="number" select="string($line/@number)"/>
    <xsl:variable name="digits" select="string-length(replace($number, '[^0-9]', ''))"/>
    <xsl:variable name="size" select="efx:heading-size($level)"/>
    <xsl:sequence select="if ($number = '') then 0
        else round(($digits * 0.556 + (string-length($number) - $digits + 2) * 0.278) * $size * 100) div 100"/>
  </xsl:function>

  <#-- The text of a heading, as the bookmarks, the table of contents and the running header show it: its number, then
       what it displays. -->
  <xsl:function name="efx:heading-text" as="xs:string">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:sequence select="normalize-space(string-join(($line/@number, efx:text($line/l:text)), ' '))"/>
  </xsl:function>

  <#--
    A normal line with a caption is a row of two columns: the caption in grey, and the content, whose column starts at
    the same place for all lines of the PDF, 200pt from the left edge, however far the lines are indented under their
    heading or their bullet (tunnel parameter "content-start"); a nested line is indented in the caption column only.
    A line whose caption has no content and has lines nested in it, such as "Roles of this organisation:", shows its
    caption over them. A normal line without a caption shows what it displays, indented like a caption.
  -->
  <xsl:template match="l:line[@style = 'normal'][efx:displays(.)]" mode="pdf">
    <xsl:param name="target" as="xs:boolean" tunnel="yes"/>
    <xsl:param name="content-start" as="xs:double" tunnel="yes" select="0"/>
    <xsl:variable name="indent" select="concat(efx:depth(.) * 18, 'pt')"/>
    <xsl:variable name="caption-only" select="l:text/l:caption and efx:text(efx:value(.)) = '' and l:line[efx:displays(.)]"/>
    <xsl:choose>
      <xsl:when test="l:text/l:caption and not($caption-only)">
        <fo:list-block provisional-distance-between-starts="{200 - $content-start}pt" provisional-label-separation="6mm"
            space-before="3pt">
          <xsl:if test="$target and @id"><xsl:attribute name="id" select="efx:target-id(.)"/></xsl:if>
          <fo:list-item>
            <fo:list-item-label end-indent="label-end()">
              <fo:block margin-left="{$indent}" color="#666666"><xsl:apply-templates select="l:text/l:caption/node()" mode="inline"/></fo:block>
            </fo:list-item-label>
            <fo:list-item-body start-indent="body-start()">
              <fo:block><xsl:apply-templates select="l:text/l:content/node()" mode="inline"/></fo:block>
            </fo:list-item-body>
          </fo:list-item>
        </fo:list-block>
      </xsl:when>
      <xsl:otherwise>
        <fo:block margin-left="{$indent}" space-before="3pt">
          <xsl:if test="$target and @id"><xsl:attribute name="id" select="efx:target-id(.)"/></xsl:if>
          <xsl:choose>
            <xsl:when test="$caption-only">
              <xsl:attribute name="color">#666666</xsl:attribute>
              <xsl:apply-templates select="l:text/l:caption/node()" mode="inline"/>
              <xsl:text>:</xsl:text>
            </xsl:when>
            <xsl:otherwise>
              <xsl:apply-templates select="l:text/node()" mode="inline"/>
            </xsl:otherwise>
          </xsl:choose>
        </fo:block>
      </xsl:otherwise>
    </xsl:choose>
    <xsl:apply-templates select="l:line" mode="pdf"/>
  </xsl:template>

  <#--
    A bulleted line is an item of a list: a disc, then its text ("caption: content", the caption in grey), and the
    lines nested in it under its text. Under a normal line, the disc is where the nested lines start. The lines nested
    in it know where they start (tunnel parameter "content-start"), so that the content of their captions is in the
    same column as everywhere else.
  -->
  <xsl:template match="l:line[@style = 'bulleted'][efx:displays(.)]" mode="pdf">
    <xsl:param name="target" as="xs:boolean" tunnel="yes"/>
    <xsl:param name="content-start" as="xs:double" tunnel="yes" select="0"/>
    <fo:list-block provisional-distance-between-starts="14pt" provisional-label-separation="4pt" space-before="2pt"
        margin-left="{efx:depth(.) * 18}pt">
      <xsl:if test="$target and @id"><xsl:attribute name="id" select="efx:target-id(.)"/></xsl:if>
      <fo:list-item>
        <fo:list-item-label end-indent="label-end()"><fo:block>•</fo:block></fo:list-item-label>
        <fo:list-item-body start-indent="body-start()">
          <fo:block>
            <xsl:if test="l:text/l:caption">
              <fo:inline color="#666666"><xsl:apply-templates select="l:text/l:caption/node()" mode="inline"/>: </fo:inline>
            </xsl:if>
            <xsl:apply-templates select="efx:value(.)" mode="inline"/>
          </fo:block>
          <xsl:apply-templates select="l:line" mode="pdf">
            <xsl:with-param name="content-start" select="$content-start + efx:depth(.) * 18 + 14" tunnel="yes"/>
          </xsl:apply-templates>
        </fo:list-item-body>
      </fo:list-item>
    </fo:list-block>
  </xsl:template>

  <#-- How deep a line is nested in normal lines, counted from the nearest bulleted line or heading above it, if any: a
       bulleted line already indents what is nested in it, and a heading sets where the lines under it start. -->
  <xsl:function name="efx:depth" as="xs:integer">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:variable name="boundary" select="$line/ancestor::l:line[@style = ('bulleted', 'heading')][1]"/>
    <xsl:sequence select="count($line/ancestor::l:line[@style = 'normal'][empty($boundary) or . >> $boundary])"/>
  </xsl:function>

  <#--
    The id of a line of the notice in the PDF, which the table of contents, the bookmarks and the internal links point
    to: its id from the view template, which a navigation entry links to, or an id of its own for a line without one.
    The same id can be written twice, when the same template line is displayed twice for the same element of the
    notice; only the first of them keeps it, because an id must be unique in the PDF.
  -->
  <xsl:function name="efx:target-id" as="xs:string">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:sequence select="if ($line/@id and $line is efx:line-with-id($line/@id, root($line)))
        then string($line/@id) else generate-id($line)"/>
  </xsl:function>

  <#-- The line of the notice that has an id: the first one that is printed. -->
  <xsl:function name="efx:line-with-id" as="element(l:line)?">
    <xsl:param name="id" as="xs:string"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:sequence select="key('efx:line-id', $id, $body)[efx:displays(.)][1]"/>
  </xsl:function>

  <#--
    The entries of the table of contents and of the bookmarks: the lines of the navigation section that link to a line
    of the notice; or, when the view template has no navigation section, the headings of the notice. A navigation
    section that displays nothing for a notice gives no entries.
  -->
  <xsl:function name="efx:toc-entries" as="element(l:line)*">
    <xsl:param name="navigation" as="document-node()?"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:sequence select="(if (exists($navigation)) then $navigation else $body)//l:line[efx:is-entry(., $body)]"/>
  </xsl:function>

  <xsl:function name="efx:is-entry" as="xs:boolean">
    <xsl:param name="line" as="element(l:line)"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:sequence select="if (root($line) is $body)
        then $line/@style = 'heading' and efx:displays($line)
        else exists($line/@id) and exists(efx:line-with-id($line/@id, $body)) and efx:heading-text($line) != ''"/>
  </xsl:function>

  <#-- The entry an entry is under: the nearest line above it that is an entry too. -->
  <xsl:function name="efx:parent-entry" as="element(l:line)?">
    <xsl:param name="entry" as="element(l:line)"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:sequence select="$entry/ancestor::l:line[efx:is-entry(., $body)][1]"/>
  </xsl:function>

  <#-- Where an entry points: the line of the notice that a navigation entry links to, or the heading itself. -->
  <xsl:function name="efx:entry-target" as="xs:string">
    <xsl:param name="entry" as="element(l:line)"/>
    <xsl:param name="body" as="document-node()"/>
    <xsl:sequence select="if (root($entry) is $body) then efx:target-id($entry)
        else efx:target-id(efx:line-with-id($entry/@id, $body))"/>
  </xsl:function>

  <#-- A bookmark: the text of an entry, with the entries under it; the bookmarks of the first level are open. -->
  <xsl:template match="l:line" mode="bookmark">
    <xsl:param name="body" as="document-node()" tunnel="yes"/>
    <xsl:variable name="entry" select="."/>
    <fo:bookmark internal-destination="{efx:entry-target(., $body)}"
        starting-state="{if (exists(efx:parent-entry(., $body))) then 'hide' else 'show'}">
      <fo:bookmark-title><xsl:value-of select="efx:heading-text(.)"/></fo:bookmark-title>
      <xsl:apply-templates select=".//l:line[efx:is-entry(., $body)][efx:parent-entry(., $body) is $entry]" mode="bookmark"/>
    </fo:bookmark>
  </xsl:template>

  <#-- A line of the table of contents: the text of an entry, indented under the entry it is under, then dots and the
       page it points to. The whole line is a link. -->
  <xsl:template match="l:line" mode="toc">
    <xsl:param name="body" as="document-node()" tunnel="yes"/>
    <xsl:variable name="target" select="efx:entry-target(., $body)"/>
    <xsl:variable name="depth" select="count(ancestor::l:line[efx:is-entry(., $body)])"/>
    <fo:block margin-left="{$depth * 18}pt" text-align-last="justify" space-before="{if ($depth = 0) then '6pt' else '0pt'}"
        font-size="{if ($depth = 0) then '12pt' else '10.5pt'}">
      <xsl:if test="$depth = 0"><xsl:attribute name="font-weight">bold</xsl:attribute></xsl:if>
      <fo:basic-link internal-destination="{$target}">
        <xsl:value-of select="efx:breakable(efx:heading-text(.))"/>
        <fo:leader leader-pattern="dots" color="#999999"/>
        <fo:page-number-citation ref-id="{$target}"/>
      </fo:basic-link>
    </fo:block>
  </xsl:template>

  <#--
    The text of a line: free text, labels and values as they are, links as links of the PDF, line breaks as line
    breaks.

    A word that is longer than a column is wide could not be broken and would run off the page. So that nothing is
    lost, a word gets a zero-width space every 12 characters, where the line can be broken when it has to be: the word
    is still printed in full, and a zero-width space is not part of the text of the PDF (it does not show when the text
    is copied or searched). When a word still does not fit, in a narrow column or in characters of the widest kind,
    the PDF generator lays the notice out again with BREAK_ANYWHERE, and every word can then be broken between any two
    of its characters.
  -->
  <xsl:template match="text()" mode="inline">
    <xsl:value-of select="efx:breakable(.)"/>
  </xsl:template>

  <xsl:function name="efx:breakable" as="xs:string">
    <xsl:param name="text" as="xs:string"/>
    <#-- A zero-width space is put after every character, or after every 12 characters, then taken out again at the
         end of a word: a line broken there would start with the space that follows. -->
    <xsl:sequence select="replace(
        if ($BREAK_ANYWHERE) then replace($text, '([^\s&#x200B;])', '$1&#x200B;')
        else replace($text, '([^\s&#x200B;]{12})', '$1&#x200B;'),
        '&#x200B;(\s|$)', '$1')"/>
  </xsl:function>

  <#-- A link to "#id" goes to the line of the notice with that id, when there is one; other links go to their address.
       A link to an id that the notice does not display is printed as text only. -->
  <xsl:template match="l:link" mode="inline">
    <xsl:param name="body" as="document-node()" tunnel="yes"/>
    <xsl:variable name="internal" select="starts-with(@href, '#')"/>
    <xsl:variable name="line" select="if ($internal) then efx:line-with-id(substring(@href, 2), $body) else ()"/>
    <xsl:choose>
      <xsl:when test="not($internal)">
        <fo:basic-link external-destination="url('{@href}')" color="#0e47cb" text-decoration="underline">
          <xsl:apply-templates mode="inline"/>
        </fo:basic-link>
      </xsl:when>
      <xsl:when test="exists($line)">
        <fo:basic-link internal-destination="{efx:target-id($line)}" color="#0e47cb" text-decoration="underline">
          <xsl:apply-templates mode="inline"/>
        </fo:basic-link>
      </xsl:when>
      <xsl:otherwise>
        <xsl:apply-templates mode="inline"/>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:template>

  <#-- An identifier (a value of a field of type id or id-ref, see value_of.ftl): in Liberation Mono, slightly smaller so
       that it looks as large as the text around it. -->
  <xsl:template match="l:mono" mode="inline">
    <fo:inline font-family="Liberation Mono, DejaVu Sans" font-size="0.92em">
      <xsl:apply-templates mode="inline"/>
    </fo:inline>
  </xsl:template>

  <#-- The label "undisclosed" that replaces a masked value (see withholdable.ftl): in a box, as on the HTML page, in
       the style of a neutral badge of the TED design system (gray-75 bold on gray-10). -->
  <xsl:template match="l:undisclosed" mode="inline">
    <fo:inline background-color="#eeeeee" color="#666666" font-weight="bold" font-size="0.875em"
        padding-start="3pt" padding-end="3pt" padding-before="1pt" padding-after="1pt">
      <xsl:apply-templates mode="inline"/>
    </fo:inline>
  </xsl:template>

  <#-- A link inside a link: a value that is a link because of its field type (see value_of.ftl), in the text of a link
       that the template asks for (see hyperlink.ftl). The link that the template asks for wins: the value is text only. -->
  <xsl:template match="l:link[ancestor::l:link]" mode="inline">
    <xsl:apply-templates mode="inline"/>
  </xsl:template>

  <#-- A line break inside a line: a line separator, which FOP breaks the line at (two of them leave an empty line). -->
  <xsl:template match="l:br" mode="inline">
    <xsl:text>&#x2028;</xsl:text>
  </xsl:template>

  <xsl:template match="*" mode="inline">
    <xsl:apply-templates mode="inline"/>
  </xsl:template>

  <#-- The templates are called by the markup inserted in the body above. -->
  <#list templates as template>
    ${template}
  </#list>
</xsl:stylesheet>
