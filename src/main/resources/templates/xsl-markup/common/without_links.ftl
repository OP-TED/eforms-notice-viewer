<#--
  The text of a link that the template asks for (see hyperlink.ftl) can hold a value that is displayed as a link
  because of its field type, such as an e-mail address (see value_of.ftl). A link cannot hold another link, so the
  link that the template asks for wins: in its text, such a value is displayed as plain text. This mode copies the
  text of the link without the links in it.
-->
<xsl:template match="a" mode="efx:without-links">
  <xsl:apply-templates mode="efx:without-links"/>
</xsl:template>

<xsl:template match="@* | node()" mode="efx:without-links">
  <xsl:copy>
    <xsl:apply-templates select="@* | node()" mode="efx:without-links"/>
  </xsl:copy>
</xsl:template>
