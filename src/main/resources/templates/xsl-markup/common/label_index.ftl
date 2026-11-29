<#--
  The index of the labels, on their keys. The processor builds it once for each label file, so that a label is reached
  directly instead of by going through all the labels (see label_from_key.ftl and label_from_expression.ftl).

  The index is named in the efx namespace, so that it cannot clash with a dictionary of the view template, which
  becomes an index too.
-->
<xsl:key name="efx:label" match="entry" use="@key"/>
