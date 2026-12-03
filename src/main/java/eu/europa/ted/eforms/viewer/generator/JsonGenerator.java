package eu.europa.ted.eforms.viewer.generator;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import javax.xml.XMLConstants;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.URIResolver;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.Validate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import eu.europa.ted.eforms.viewer.NoticeViewerConstants;
import net.sf.saxon.lib.FeatureKeys;
import net.sf.saxon.trace.TimingTraceListener;

public class JsonGenerator {
  private static final Logger logger = LoggerFactory.getLogger(JsonGenerator.class);

  private static final String MSG_INVALID_XML_CONTENTS = "Invalid XML contents";
  private static final String MSG_INVALID_XSL_CONTENTS = "Invalid XSL contents";
  private static final String MSG_UNDEFINED_LANGUAGE = "Undefined language";
  private static final String MSG_UNDEFINED_OUTPUT = "Undefined output";
  private static final String MSG_UNDEFINED_VIEW_ID = "Undefined view ID";

  private final Charset charset;
  private final boolean profileXslt;
  private final URIResolver uriResolver;

  public JsonGenerator(final Charset charset, final URIResolver uriResolver,
      final boolean profileXslt) {
    this.charset = ObjectUtils.getIfNull(charset, NoticeViewerConstants.DEFAULT_CHARSET);
    this.profileXslt = profileXslt;
    this.uriResolver = uriResolver;
  }

  private JsonGenerator(final Builder builder) {
    this(builder.charset, builder.uriResolver, builder.profileXslt);
  }

  /**
   * Generates HTML and writes the result to a file.
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xmlPath The path of the notice XML file
   * @param xslContents The contents of the XSL template
   * @param outputFile The target output file
   * @return The path of the output file
   * @throws TransformerException when the XSL transformation fails
   * @throws IOException when the XML/XSL contents cannot be loaded or the output file cannot be
   *         written to
   */
  public Path generateFile(final String language, final String viewId, final Path xmlPath,
      final String xslContents, final Path outputFile) throws IOException, TransformerException {
    Validate.notNull(xmlPath, "Undefined XML file path");
    if (!Files.isRegularFile(xmlPath)) {
      throw new FileNotFoundException(xmlPath.toString());
    }

    logger.info("Loading notice XML from file [{}]", xmlPath);
    final String xmlContents = Files.readString(xmlPath, charset);

    return generateFile(language, viewId, xmlContents, xslContents, outputFile);
  }

  /**
   * Generates HTML using a notice XML string as input and a XSL template. It writes the results to
   * a file.
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xmlContents The contents of the notice XML
   * @param xslContents The contents of the XSL template
   * @param outputFile The target output file
   * @return The path of the output file
   * @throws TransformerException when the XSL transformation fails
   * @throws IOException when the XML/XSL contents cannot be loaded or the output file cannot be
   *         written to
   */
  public Path generateFile(final String language, final String viewId, final String xmlContents,
      final String xslContents, final Path outputFile) throws IOException, TransformerException {
    Validate.notBlank(xmlContents, MSG_INVALID_XML_CONTENTS);
    Validate.notBlank(xslContents, MSG_INVALID_XSL_CONTENTS);

    final Path htmlPath =
        ObjectUtils.getIfNull(outputFile, NoticeViewerConstants.OUTPUT_FOLDER_HTML
            .resolve(MessageFormat.format("{0}-{1}.html", viewId, language)));

    logger.debug("Writing HTML for view ID [{}] to file [{}]", viewId, htmlPath);

    Files.createDirectories(htmlPath.getParent());
    final StreamResult output = new StreamResult(htmlPath.toFile());

    applyXslTransformation(language, viewId, xmlContents, xslContents, output);

    logger.debug("Wrote HTML for view ID [{}] to file [{}]", viewId, htmlPath);

    return htmlPath;
  }

  /**
   * Generates HTML using a notice XML file as input and a XSL template. It returns the contents as
   * a string.
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xmlPath The path of the notice XML file
   * @param xslContents The contents of the XSL template
   * @return The generated HTML content as a string
   * @throws FileNotFoundException when the XML file cannot found
   * @throws TransformerException when the XSL transformation fails
   * @throws IOException when the XML/XSL contents cannot be loaded
   */
  public String generateString(final String language, final String viewId, final Path xmlPath,
      final String xslContents) throws TransformerException, IOException {
    Validate.notNull(xmlPath, "Undefined XML file path");
    if (!Files.isRegularFile(xmlPath)) {
      throw new FileNotFoundException(xmlPath.toString());
    }

    logger.info("Loading notice XML from file [{}]", xmlPath);

    final String xmlContents = Files.readString(xmlPath, charset);

    return generateString(language, viewId, xmlContents, xslContents);
  }

  /**
   * Generates HTML using a notice XML string as input and a XSL template. It returns the contents
   * as a string.
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xmlContents The contents of the notice XML
   * @param xslContents The contents of the XSL template
   * @return The generated HTML content as a string
   * @throws TransformerException when the XSL transformation fails
   * @throws IOException when the XML/XSL contents cannot be loaded
   */
  public String generateString(final String language, final String viewId, final String xmlContents,
      final String xslContents) throws TransformerException, IOException {
    Validate.notBlank(language, MSG_UNDEFINED_LANGUAGE);
    Validate.notBlank(xmlContents, MSG_INVALID_XML_CONTENTS);
    Validate.notBlank(xslContents, MSG_INVALID_XSL_CONTENTS);

    logger.debug("Generating JSON as string for language [{}] and view ID [{}]", language, viewId);

    try (final ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
      final StreamResult output = new StreamResult(outputStream);

      applyXslTransformation(language, viewId, xmlContents, xslContents, output);

      final String json = outputStream.toString(charset);

      // Ensure the JSON can be parsed. Jackson 3 reports a parsing failure with an unchecked
      // exception, which is turned back into the IOException that this method declares.
      try {
        new ObjectMapper().readTree(json);
      } catch (JacksonException e) {
        throw new IOException("The generated JSON cannot be parsed", e);
      }

      logger.info("Finished generating JSON as string for language [{}] and view ID [{}]", language,
          viewId);
      logger.trace("Generated JSON:\n{}", json);

      return json;
    }
  }

  /**
   * Applies an XSL transformation on a notice XML using a XSL template, both passed as strings.
   * <p>
   * The output is written to the provided {@link StreamResult} instance.
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xmlContents The contents of the notice XML
   * @param xslContents The contents of the XSL template
   * @param output Output for the transformation, as a {@link StreamResult} instance
   * @throws TransformerException when the XSL transformation fails
   * @throws IOException when the XML/XSL contents cannot be loaded
   */
  private void applyXslTransformation(final String language, final String viewId,
      final String xmlContents, final String xslContents, final StreamResult output)
      throws TransformerException, IOException {
    Validate.notBlank(language, MSG_UNDEFINED_LANGUAGE);
    Validate.notBlank(viewId, MSG_UNDEFINED_VIEW_ID);
    Validate.notBlank(xmlContents, MSG_INVALID_XML_CONTENTS);
    Validate.notBlank(xslContents, MSG_INVALID_XSL_CONTENTS);
    Validate.notNull(output, MSG_UNDEFINED_OUTPUT);

    try (InputStream xmlInput = IOUtils.toInputStream(xmlContents, charset)) {
      final Transformer transformer = getTransformer(language, viewId, xslContents);
      final Source xmlSource = new StreamSource(xmlInput);

      logger.debug("Applying XSL transformation for language [{}] and view ID [{}]", language,
          viewId);
      logger.trace("XML contents:\n{}", xmlContents);
      logger.trace("XSL contents:\n{}", xslContents);

      transformer.transform(xmlSource, output);

      logger.debug("XSL transformation succeeded for language [{}] and view ID [{}]", language,
          viewId);
    }
  }

  /**
   * Creates and configures a {@link TransformerFactory}
   *
   * @return A configured {@link TransformerFactory} instance
   * @throws TransformerConfigurationException when the configuration fails
   */
  private TransformerFactory getTransformerFactory() throws TransformerConfigurationException {
    logger.debug("Creating XSL transformer factory");

    // XSL for input transformation.
    final TransformerFactory factory = TransformerFactory.newInstance();

    // SECURITY SETUP.
    // https://stackoverflow.com/questions/40649152/how-to-prevent-xxe-attack
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

    if (uriResolver != null) {
      factory.setURIResolver(uriResolver);
    }

    logger.debug("Successfully created XSL transformer factory");

    return factory;
  }

  /**
   * Creates and configures a {@link Transformer}
   *
   * @param language The language to use as a two letter code
   * @param viewId The view ID corresponding to the XSL template.
   * @param xslContents The contents of the XSL template
   * @return A configured {@link Transformer} instance
   * @throws TransformerConfigurationException when the configuration fails
   * @throws IOException when the XSL contents cannot be loaded
   */
  private Transformer getTransformer(final String language, final String viewId,
      final String xslContents) throws TransformerConfigurationException, IOException {
    Validate.notBlank(language, MSG_UNDEFINED_LANGUAGE);
    Validate.notBlank(viewId, MSG_UNDEFINED_VIEW_ID);
    Validate.notBlank(xslContents, MSG_INVALID_XSL_CONTENTS);

    final TransformerFactory factory = getTransformerFactory();

    if (profileXslt) {
      final Path xsltProfilePath = NoticeViewerConstants.OUTPUT_FOLDER_PROFILER
          .resolve(MessageFormat.format("{0}-{1}-xslt_profile.html", viewId, language));
      Files.createDirectories(xsltProfilePath.getParent());

      logger.info("XSLT profiling is enabled. The result can be found at: {}", xsltProfilePath);

      factory.setAttribute(FeatureKeys.TRACE_LISTENER_CLASS, TimingTraceListener.class.getName());
      factory.setAttribute(FeatureKeys.TRACE_LISTENER_OUTPUT_FILE, xsltProfilePath.toString());
    }

    logger.debug("Creating XSL transformer for language [{}] and view ID [{}]", language, viewId);

    try (InputStream xslInput = IOUtils.toInputStream(xslContents, charset)) {
      Validate.notNull(xslInput, "XSL input stream is null");

      final Source xslSource = new StreamSource(xslInput);
      final Transformer transformer = factory.newTransformer(xslSource);
      Validate.notNull(transformer, "No transformer was created");

      transformer.setOutputProperty(OutputKeys.ENCODING, charset.name());
      transformer.setParameter("LANGUAGE", language);

      logger.debug("Successfully created XSL transformer for language [{}] and view ID [{}]",
          language, viewId);

      return transformer;
    }
  }

  /**
   * Builder class for {@link JsonGenerator} instances
   */
  public static final class Builder {
    // required parameters

    // optional parameters
    private Charset charset;
    private boolean profileXslt;
    private URIResolver uriResolver;

    /**
     * Creates a new Builder instance.
     * 
     * @return A new Builder instance
     */
    public static Builder create() {
      return new Builder();
    }

    
    /**
     * Sets the character set to be used for HTML output and file reading.
     * 
     * @param charset The character set to be used for the HTML output and for reading the XSL
     *        template and the notice XML
     * @return A {@link Builder} instance
     */
    public Builder withCharset(final Charset charset) {
      this.charset = charset;
      return this;
    }

    
    /**
     * Enables or disables XSLT profiling.
     * 
     * @param profileXslt If true, Enables XSLT profiling
     * @return A {@link Builder} instance
     */
    public Builder withProfileXslt(final boolean profileXslt) {
      this.profileXslt = profileXslt;
      return this;
    }

    /**
     * Sets the URI resolver for XSL transformations.
     * 
     * @param uriResolver The URI resolver to be used during the XSL transformation
     * @return A {@link Builder} instance
     */
    public Builder withUriResolver(final URIResolver uriResolver) {
      this.uriResolver = uriResolver;
      return this;
    }

    
    /**
     * Builds and returns a configured JsonGenerator instance.
     * 
     * @return A configured {@link JsonGenerator} instance
     */
    public JsonGenerator build() {
      return new JsonGenerator(this);
    }
  }
}
