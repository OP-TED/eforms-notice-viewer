<#--
    Available variables:
    - key: The key to use for rendering
    - quantity: Optional. A numeric expression used to select the plural form of the label.
    The PDF shows the label as text.
-->
<xsl:variable name="key" select="${key}"/>
<#if quantity?has_content>
    <#--
        Look for the form of the label that matches the quantity (e.g. unit-week.few), then the general
        plural (unit-week.plural), then the singular (unit-week). If none exists, display the key.
    -->
    <xsl:variable name="plural" select="concat($key, efx:plural-label-suffix(xs:decimal(${quantity})))"/>
    <xsl:value-of select="($labels/key('efx:label', $plural)/text(), $labels/key('efx:label', concat($key, '.plural'))/text(), $labels/key('efx:label', $key)/text(), concat('{', $key, '}'))[1]"/>
<#else>
    <xsl:value-of select="($labels/key('efx:label', $key)/text(), concat('{', $key, '}'))[1]"/>
</#if>