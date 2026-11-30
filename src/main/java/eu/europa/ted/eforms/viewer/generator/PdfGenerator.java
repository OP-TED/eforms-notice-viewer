package eu.europa.ted.eforms.viewer.generator;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.xml.XMLConstants;
import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.URIResolver;
import javax.xml.transform.sax.SAXResult;
import javax.xml.transform.stream.StreamSource;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.Validate;
import org.apache.fop.apps.FOPException;
import org.apache.fop.apps.FOUserAgent;
import org.apache.fop.apps.Fop;
import org.apache.fop.apps.FopConfParser;
import org.apache.fop.apps.FopFactory;
import org.apache.fop.apps.MimeConstants;
import org.apache.fop.events.Event;
import org.apache.fop.events.EventFormatter;
import org.apache.fop.events.EventListener;
import org.apache.fop.events.model.EventSeverity;
import org.apache.xmlgraphics.io.Resource;
import org.apache.xmlgraphics.io.ResourceResolver;
import org.apache.fop.apps.io.ResourceResolverFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xml.sax.SAXException;
import eu.europa.ted.eforms.viewer.NoticeViewerConstants;

/**
 * Prints a notice as a PDF.
 *
 * <p>
 * The XSL transformation of the notice (made by {@link XslGenerator} with the qualifier
 * {@link XslGenerator#PDF}) writes the notice as XSL-FO, which Apache FOP lays out on pages as it
 * receives it: the XSL-FO is not stored in between.
 *
 * <p>
 * The PDF is tagged and conforms to PDF/A-2a. Its fonts come with the notice viewer and are embedded
 * in it: Liberation Sans, and DejaVu Sans for the characters that Liberation Sans does not have, and
 * Liberation Mono for identifiers (see pdf/fop.xconf). A character that none of the fonts of its text
 * has is printed as "#" and reported in the log.
 *
 * <p>
 * Nothing that the notice displays may be lost. When something does not fit where it is printed,
 * FOP would print it beyond the edge of its page or region. The notice is then laid out a second
 * time, with every word breakable after any of its characters (the stylesheet parameter
 * BREAK_ANYWHERE): a word that is wider than its column, in a narrow column or in very wide
 * characters, then wraps. When something still does not fit, the PDF is not written and a
 * {@link PdfLayoutException} is thrown instead. The PDF is therefore kept in memory until it is
 * complete, and only then written out.
 *
 * <p>
 * FOP is set up once, when the first PDF is printed, and then shared by all PDFs: its fonts and
 * its configuration are loaded and a first, small document is printed before any notice is. PDFs
 * can then be printed in parallel. The compiled XSL transformations of the last
 * {@value #COMPILED_STYLESHEETS} stylesheets are kept too.
 */
public class PdfGenerator {
  private static final Logger logger = LoggerFactory.getLogger(PdfGenerator.class);

  private static final String MSG_INVALID_XML_CONTENTS = "Invalid XML contents";
  private static final String MSG_INVALID_XSL_CONTENTS = "Invalid XSL contents";
  private static final String MSG_UNDEFINED_LANGUAGE = "Undefined language";
  private static final String MSG_UNDEFINED_OUTPUT = "Undefined output";
  private static final String MSG_UNDEFINED_VIEW_ID = "Undefined view ID";

  /** How many compiled XSL transformations are kept. */
  static final int COMPILED_STYLESHEETS = 16;

  /**
   * The events of FOP that mean that something does not fit where it is printed, and is printed
   * beyond the edge of its page or region.
   */
  private static final Set<String> OVERFLOW_EVENTS = Set.of(
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.rowTooTall",
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.objectTooWide",
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.viewportIPDOverflow",
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.viewportBPDOverflow",
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.staticRegionOverflow",
      "org.apache.fop.layoutmgr.BlockLevelEventProducer.regionOverflow",
      "org.apache.fop.layoutmgr.inline.InlineLevelEventProducer.lineOverflows");

  /** The event of FOP for a character that no font has. */
  private static final String MISSING_GLYPH_EVENT =
      "org.apache.fop.fonts.FontEventProducer.glyphNotAvailable";

  private static final Map<String, Templates> compiledStylesheets =
      Collections.synchronizedMap(new LinkedHashMap<>(COMPILED_STYLESHEETS, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Templates> eldest) {
          return size() > COMPILED_STYLESHEETS;
        }
      });

  private final Charset charset;
  private final URIResolver uriResolver;
  private final boolean showSummary;
  private final boolean showTableOfContents;

  /**
   * @param charset The character set of the notice XML when it is read from a file
   * @param uriResolver The URI resolver of the XSL transformation (it finds the label files)
   * @param showSummary Whether the PDF shows the summary section of the view template
   * @param showTableOfContents Whether the PDF shows a table of contents
   */
  public PdfGenerator(final Charset charset, final URIResolver uriResolver,
      final boolean showSummary, final boolean showTableOfContents) {
    this.charset = ObjectUtils.defaultIfNull(charset, NoticeViewerConstants.DEFAULT_CHARSET);
    this.uriResolver = uriResolver;
    this.showSummary = showSummary;
    this.showTableOfContents = showTableOfContents;
  }

  private PdfGenerator(final Builder builder) {
    this(builder.charset, builder.uriResolver, builder.showSummary, builder.showTableOfContents);
  }

  /**
   * Prints a notice as a PDF file. The file is written only when the PDF is complete: it is first
   * written next to it under another name, then renamed.
   *
   * @param language The language as a two letter code
   * @param viewId The view ID corresponding to the XSL template
   * @param xmlPath The path of the notice XML file
   * @param xslContents The XSL transformation made for the PDF
   * @param outputFile The PDF file, or null for build/output-pdf/{viewId}-{language}.pdf
   * @return The path of the PDF file
   * @throws IOException when the notice cannot be read or the PDF cannot be written
   * @throws TransformerException when the XSL transformation or the layout fails
   */
  public Path generateFile(final String language, final String viewId, final Path xmlPath,
      final String xslContents, final Path outputFile) throws IOException, TransformerException {
    Validate.notNull(xmlPath, "Undefined XML file path");
    if (!Files.isRegularFile(xmlPath)) {
      throw new FileNotFoundException(xmlPath.toString());
    }
    logger.info("Loading notice XML from file [{}]", xmlPath);
    return generateFile(language, viewId, Files.readString(xmlPath, charset), xslContents,
        outputFile);
  }

  /**
   * Prints a notice as a PDF file. The file is written only when the PDF is complete: it is first
   * written next to it under another name, then renamed.
   *
   * @param language The language as a two letter code
   * @param viewId The view ID corresponding to the XSL template
   * @param xmlContents The notice XML
   * @param xslContents The XSL transformation made for the PDF
   * @param outputFile The PDF file, or null for build/output-pdf/{viewId}-{language}.pdf
   * @return The path of the PDF file
   * @throws IOException when the PDF cannot be written
   * @throws TransformerException when the XSL transformation or the layout fails
   */
  public Path generateFile(final String language, final String viewId, final String xmlContents,
      final String xslContents, final Path outputFile) throws IOException, TransformerException {
    final Path pdfPath = ObjectUtils.defaultIfNull(outputFile,
        NoticeViewerConstants.OUTPUT_FOLDER_PDF
            .resolve(MessageFormat.format("{0}-{1}.pdf", viewId, language)))
        .toAbsolutePath();
    Files.createDirectories(pdfPath.getParent());
    // Not Files.createTempFile, which would give the PDF file permissions for its owner only.
    final Path partial = pdfPath.resolveSibling(
        pdfPath.getFileName() + "." + UUID.randomUUID() + ".part");
    try {
      final byte[] pdf = generateBytes(language, viewId, xmlContents, xslContents);
      try (OutputStream output = new BufferedOutputStream(
          Files.newOutputStream(partial, StandardOpenOption.CREATE_NEW))) {
        output.write(pdf);
      }
      try {
        Files.move(partial, pdfPath, StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(partial, pdfPath, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(partial);
    }
    logger.debug("Wrote PDF for view ID [{}] to file [{}]", viewId, pdfPath);
    return pdfPath;
  }

  /**
   * Prints a notice as a PDF, in memory.
   *
   * @param language The language as a two letter code
   * @param viewId The view ID corresponding to the XSL template
   * @param xmlContents The notice XML
   * @param xslContents The XSL transformation made for the PDF
   * @return The PDF
   * @throws IOException when the PDF cannot be written
   * @throws TransformerException when the XSL transformation or the layout fails
   */
  public byte[] generateBytes(final String language, final String viewId,
      final String xmlContents, final String xslContents)
      throws IOException, TransformerException {
    Validate.notBlank(language, MSG_UNDEFINED_LANGUAGE);
    Validate.notBlank(viewId, MSG_UNDEFINED_VIEW_ID);
    Validate.notBlank(xmlContents, MSG_INVALID_XML_CONTENTS);
    Validate.notBlank(xslContents, MSG_INVALID_XSL_CONTENTS);

    logger.debug("Printing a PDF for language [{}] and view ID [{}]", language, viewId);
    final Templates templates = compile(xslContents);
    byte[] pdf;
    try {
      pdf = layOut(templates, language, viewId, xmlContents, false);
    } catch (PdfLayoutException e) {
      logger.info("The PDF of view [{}] in language [{}] did not fit on its pages ({}); laying it out "
          + "again with words breakable anywhere", viewId, language, e.getProblems().get(0));
      pdf = layOut(templates, language, viewId, xmlContents, true);
    }
    logger.debug("Printed a PDF for language [{}] and view ID [{}]", language, viewId);
    return pdf;
  }

  /**
   * Prints a notice as a PDF, to a stream. The PDF is written to the stream once it is complete:
   * when an exception is thrown, nothing has been written. The stream is not closed.
   *
   * @param language The language as a two letter code
   * @param viewId The view ID corresponding to the XSL template
   * @param xmlContents The notice XML
   * @param xslContents The XSL transformation made for the PDF
   * @param output The stream that receives the PDF
   * @throws IOException when the notice cannot be read
   * @throws TransformerException when the XSL transformation or the layout fails
   */
  public void generate(final String language, final String viewId, final String xmlContents,
      final String xslContents, final OutputStream output)
      throws IOException, TransformerException {
    Validate.notNull(output, MSG_UNDEFINED_OUTPUT);
    output.write(generateBytes(language, viewId, xmlContents, xslContents));
  }

  /**
   * Lays a notice out once.
   *
   * @param breakAnywhere Whether every word can be broken after any of its characters
   * @return The PDF
   * @throws PdfLayoutException when something does not fit where it is printed
   */
  private byte[] layOut(final Templates templates, final String language, final String viewId,
      final String xmlContents, final boolean breakAnywhere)
      throws IOException, TransformerException {
    final Transformer transformer = templates.newTransformer();
    if (uriResolver != null) {
      transformer.setURIResolver(uriResolver);
    }
    transformer.setParameter("LANGUAGE", language);
    transformer.setParameter("SHOW_SUMMARY", showSummary);
    transformer.setParameter("SHOW_TOC", showTableOfContents);
    transformer.setParameter("BREAK_ANYWHERE", breakAnywhere);

    final LayoutProblems problems = new LayoutProblems();
    try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      final Fop fop = SharedFop.newFop(problems, output);
      transformer.transform(new StreamSource(new StringReader(xmlContents)),
          new SAXResult(fop.getDefaultHandler()));
      problems.check(viewId, language);
      return output.toByteArray();
    } catch (FOPException e) {
      throw new TransformerException("FOP could not print the notice", e);
    }
  }

  /** The compiled XSL transformation of a stylesheet, kept for the next PDFs. */
  private static Templates compile(final String xslContents)
      throws TransformerConfigurationException {
    final String key = fingerprint(xslContents);
    Templates templates = compiledStylesheets.get(key);
    if (templates == null) {
      final TransformerFactory factory = TransformerFactory.newInstance();
      // SECURITY SETUP, as for HTML (see HtmlGenerator).
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
      templates = factory.newTemplates(new StreamSource(new StringReader(xslContents)));
      compiledStylesheets.put(key, templates);
    }
    return templates;
  }

  private static String fingerprint(final String xslContents) {
    try {
      final byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(xslContents.getBytes(StandardCharsets.UTF_8));
      final StringBuilder hex = new StringBuilder();
      for (byte b : digest) {
        hex.append(String.format("%02x", b));
      }
      return hex.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * What FOP reports while it lays out a PDF. Everything is logged (FOP no longer logs its events
   * itself once a listener is registered); what does not fit on its page also fails the PDF.
   */
  private static final class LayoutProblems implements EventListener {
    private final List<String> overflows = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void processEvent(final Event event) {
      final String message = EventFormatter.format(event);
      if (OVERFLOW_EVENTS.contains(event.getEventID())) {
        overflows.add(message);
      }
      if (MISSING_GLYPH_EVENT.equals(event.getEventID())
          || event.getSeverity() == EventSeverity.WARN) {
        logger.warn("FOP: {}", message);
      } else if (event.getSeverity() == EventSeverity.INFO) {
        logger.debug("FOP: {}", message);
      } else {
        logger.error("FOP: {}", message);
      }
    }

    void check(final String viewId, final String language) throws PdfLayoutException {
      if (!overflows.isEmpty()) {
        throw new PdfLayoutException(MessageFormat.format(
            "The PDF of view {0} in language {1} was not written: {2} line(s) or block(s) do not "
                + "fit on their page. The first one: {3}",
            viewId, language, overflows.size(), overflows.get(0)), overflows);
      }
    }
  }

  /**
   * The FOP factory shared by all PDFs. It is made, and a first document printed with it, when the
   * class is initialised, which the JVM does once, before any thread can use it: FOP loads its fonts
   * then, once for all PDFs.
   */
  private static final class SharedFop {
    private static final FopFactory FACTORY = create();

    private SharedFop() {}

    /**
     * A new Fop, which prints one PDF to the output and reports what happens to the listener. FOP
     * reads its configuration, a DOM, when it makes a Fop, and a DOM cannot be read by several
     * threads at the same time; so Fops are made one at a time. The PDFs are then printed in
     * parallel.
     */
    static Fop newFop(final EventListener listener, final OutputStream output) throws FOPException {
      synchronized (FACTORY) {
        final FOUserAgent userAgent = FACTORY.newFOUserAgent();
        userAgent.getEventBroadcaster().addEventListener(listener);
        return FACTORY.newFop(MimeConstants.MIME_PDF, userAgent, output);
      }
    }

    private static FopFactory create() {
      try (InputStream configuration = PdfGenerator.class.getResourceAsStream("/pdf/fop.xconf")) {
        Validate.notNull(configuration, "The FOP configuration pdf/fop.xconf is missing");
        final FopFactory factory = new FopConfParser(configuration, URI.create("classpath:/pdf/"),
            new ClasspathResourceResolver()).getFopFactoryBuilder().build();
        warmUp(factory);
        return factory;
      } catch (IOException | SAXException | TransformerException e) {
        throw new IllegalStateException("FOP could not be set up", e);
      }
    }

    /** Prints a small document with every font, so that FOP has loaded all it needs. */
    private static void warmUp(final FopFactory factory) throws TransformerException {
      final String document = "<fo:root xmlns:fo=\"http://www.w3.org/1999/XSL/Format\""
          + " xml:lang=\"en\" font-family=\"Liberation Sans, DejaVu Sans\">"
          + "<fo:layout-master-set><fo:simple-page-master master-name=\"page\""
          + " page-height=\"297mm\" page-width=\"210mm\"><fo:region-body/>"
          + "</fo:simple-page-master></fo:layout-master-set>"
          + "<fo:declarations><x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF"
          + " xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description"
          + " rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title><rdf:Alt>"
          + "<rdf:li xml:lang=\"x-default\">FOP</rdf:li></rdf:Alt></dc:title></rdf:Description>"
          + "</rdf:RDF></x:xmpmeta></fo:declarations>"
          + "<fo:bookmark-tree><fo:bookmark internal-destination=\"b\"><fo:bookmark-title>FOP"
          + "</fo:bookmark-title></fo:bookmark></fo:bookmark-tree>"
          + "<fo:page-sequence master-reference=\"page\"><fo:flow flow-name=\"xsl-region-body\">"
          + "<fo:block id=\"b\">FOP ‑ <fo:inline font-weight=\"bold\">FOP ‑</fo:inline>"
          + " <fo:basic-link internal-destination=\"b\">1</fo:basic-link>"
          + " <fo:page-number-citation ref-id=\"b\"/></fo:block>"
          + "</fo:flow></fo:page-sequence></fo:root>";
      try {
        final Fop fop = factory.newFop(MimeConstants.MIME_PDF, OutputStream.nullOutputStream());
        final Result result = new SAXResult(fop.getDefaultHandler());
        final Source source = new StreamSource(new StringReader(document));
        TransformerFactory.newInstance().newTransformer().transform(source, result);
      } catch (FOPException e) {
        throw new TransformerException("FOP could not print its first document", e);
      }
    }
  }

  /**
   * Finds the fonts of the PDF on the classpath (URIs "classpath:/..."). Everything else is left to
   * the resolver of FOP.
   */
  private static final class ClasspathResourceResolver implements ResourceResolver {
    private final ResourceResolver fallback = ResourceResolverFactory.createDefaultResourceResolver();

    @Override
    public Resource getResource(final URI uri) throws IOException {
      if ("classpath".equals(uri.getScheme())) {
        final InputStream stream = PdfGenerator.class.getResourceAsStream(uri.getPath());
        if (stream == null) {
          throw new FileNotFoundException(uri.toString());
        }
        return new Resource(stream);
      }
      return fallback.getResource(uri);
    }

    @Override
    public OutputStream getOutputStream(final URI uri) throws IOException {
      return fallback.getOutputStream(uri);
    }
  }

  /**
   * Builder class for {@link PdfGenerator} instances.
   */
  public static final class Builder {
    private Charset charset;
    private URIResolver uriResolver;
    private boolean showSummary = true;
    private boolean showTableOfContents = true;

    public static Builder create() {
      return new Builder();
    }

    public Builder withCharset(final Charset charset) {
      this.charset = charset;
      return this;
    }

    public Builder withUriResolver(final URIResolver uriResolver) {
      this.uriResolver = uriResolver;
      return this;
    }

    /**
     * @param showSummary Whether the PDF shows the summary section of the view template (by default
     *        it does)
     * @return A {@link Builder} instance
     */
    public Builder withSummary(final boolean showSummary) {
      this.showSummary = showSummary;
      return this;
    }

    /**
     * @param showTableOfContents Whether the PDF shows a table of contents (by default it does)
     * @return A {@link Builder} instance
     */
    public Builder withTableOfContents(final boolean showTableOfContents) {
      this.showTableOfContents = showTableOfContents;
      return this;
    }

    public PdfGenerator build() {
      return new PdfGenerator(this);
    }
  }
}
