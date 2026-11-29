package eu.europa.ted.eforms.viewer.generator;

import java.util.List;
import javax.xml.transform.TransformerException;

/**
 * Thrown when a PDF is not written because something that the notice displays does not fit on its
 * page, even with every word breakable anywhere: FOP would print it beyond the edge of the page,
 * where it cannot be read.
 */
public class PdfLayoutException extends TransformerException {
  private static final long serialVersionUID = 1L;

  private final transient List<String> problems;

  public PdfLayoutException(final String message, final List<String> problems) {
    super(message);
    this.problems = List.copyOf(problems);
  }

  /**
   * @return What FOP reported for each thing that does not fit, with where it is
   */
  public List<String> getProblems() {
    return problems;
  }
}
