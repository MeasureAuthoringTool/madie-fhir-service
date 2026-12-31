package gov.cms.madie.madiefhirservice.services;

import ca.uhn.fhir.context.FhirContext;
import gov.cms.madie.madiefhirservice.config.ElmTranslatorClientConfig;
import gov.cms.madie.madiefhirservice.dto.CqlLibraryDetails;
import gov.cms.madie.madiefhirservice.exceptions.CqlElmTranslationServiceException;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.cqframework.cql.cql2elm.CqlCompilerException;
import org.hl7.fhir.r5.model.Library;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.regex.Pattern;

@Slf4j
@Service
@AllArgsConstructor
public class ElmTranslatorClient {

  // Match a URI scheme (e.g., http:, https:, or urn:) to preserve absolute canonical references.
  private static final Pattern ABSOLUTE_URI_SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:");

  private ElmTranslatorClientConfig elmTranslatorClientConfig;
  private RestTemplate elmTranslatorRestTemplate;
  private final FhirContext fhirContextForR5;

  public Library getModuleDefinitionLibrary(
      CqlLibraryDetails libraryDetails,
      boolean recursive,
      String accessToken,
      CqlCompilerException.ErrorSeverity errorSeverity) {
    try {
      log.info(
          "Getting Module Definition Library for library: {}", libraryDetails.getLibraryName());
      URI uri =
          UriComponentsBuilder.fromUriString(
                  elmTranslatorClientConfig.getCqlElmServiceBaseUrl()
                      + elmTranslatorClientConfig.getEffectiveDataRequirementsDataUri())
              .queryParam("recursive", recursive)
              .queryParam("errorSeverity", errorSeverity)
              .build()
              .encode()
              .toUri();

      HttpHeaders headers = new HttpHeaders();
      headers.set(HttpHeaders.AUTHORIZATION, accessToken);

      HttpEntity<CqlLibraryDetails> bundleEntity = new HttpEntity<>(libraryDetails, headers);
      String effectiveDrJson =
          elmTranslatorRestTemplate
              .exchange(uri, HttpMethod.PUT, bundleEntity, String.class)
              .getBody();
      Library effectiveDataRequirements =
          fhirContextForR5.newJsonParser().parseResource(Library.class, effectiveDrJson);
      // update relative urls of Library artifacts to be canonical
      effectiveDataRequirements
          .getRelatedArtifact()
          .forEach(
              relatedArtifact -> {
                if (relatedArtifact.getDisplay().startsWith("Library")
                    && !ABSOLUTE_URI_SCHEME.matcher(relatedArtifact.getResource()).find()) {
                  relatedArtifact.setResource(
                      elmTranslatorClientConfig.getMadieUrl()
                          + "/"
                          + relatedArtifact.getResource());
                }
              });
      return effectiveDataRequirements;
    } catch (Exception ex) {
      log.error(
          "An error occurred getting effective data requirements "
              + "from the CQL to ELM translation service",
          ex);
      throw new CqlElmTranslationServiceException(
          "There was an error calling CQL-ELM translation service for getting effective data requirement",
          ex);
    }
  }

  public Library getEffectiveDataRequirements(
      CqlLibraryDetails libraryDetails,
      boolean recursive,
      String accessToken,
      CqlCompilerException.ErrorSeverity errorSeverity) {
    Library effectiveDataRequirements =
        getModuleDefinitionLibrary(libraryDetails, recursive, accessToken, errorSeverity);
    // effectiveDataRequirements needs to have fixed id: effective-data-requirements
    effectiveDataRequirements.setId("effective-data-requirements");
    return effectiveDataRequirements;
  }
}
