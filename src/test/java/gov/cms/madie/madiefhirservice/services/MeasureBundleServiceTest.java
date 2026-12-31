package gov.cms.madie.madiefhirservice.services;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.rest.api.MethodOutcome;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gov.cms.madie.madiefhirservice.config.ElmTranslatorClientConfig;
import gov.cms.madie.madiefhirservice.constants.UriConstants;
import gov.cms.madie.madiefhirservice.cql.LibraryCqlVisitorFactory;
import gov.cms.madie.madiefhirservice.dto.CqlLibraryDetails;
import gov.cms.madie.madiefhirservice.exceptions.CqlLibraryNotFoundException;
import gov.cms.madie.madiefhirservice.utils.BundleUtil;
import gov.cms.madie.madiefhirservice.utils.MeasureTestHelper;
import gov.cms.madie.madiefhirservice.utils.ResourceFileUtil;
import gov.cms.madie.models.dto.CqlLibraryDto;
import gov.cms.madie.models.measure.DefDescPair;
import gov.cms.madie.models.measure.Group;
import gov.cms.madie.models.measure.Measure;
import gov.cms.madie.models.measure.Population;
import org.cqframework.cql.cql2elm.CqlCompilerException;
import org.hl7.fhir.instance.model.api.IIdType;
import org.hl7.fhir.r4.model.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class MeasureBundleServiceTest implements ResourceFileUtil {
  @InjectMocks private MeasureBundleService measureBundleService;

  @Mock private MeasureTranslatorService measureTranslatorService;
  @Mock private LibraryTranslatorService libraryTranslatorService;
  @Mock private LibraryService libraryService;
  @Mock private HumanReadableService humanReadableService;
  @Mock private ElmTranslatorClient elmTranslatorClient;
  @Mock MethodOutcome methodOutcome;
  @Mock IIdType iidType;

  private Measure madieMeasure;
  private Library library;
  private String humanReadable;
  private org.hl7.fhir.r4.model.Measure measure;
  private org.hl7.fhir.r5.model.Library effectiveDataRequirements;

  @BeforeEach
  public void setup() {
    String madieMeasureJson = getStringFromTestResource("/measures/madie_measure.json");
    madieMeasure = MeasureTestHelper.createMadieMeasureFromJson(madieMeasureJson);

    String fhirMeasureJson = getStringFromTestResource("/measures/fhir_measure.json");
    measure =
        MeasureTestHelper.createFhirResourceFromJson(
            fhirMeasureJson, org.hl7.fhir.r4.model.Measure.class);

    String fhirLibraryJson = getStringFromTestResource("/measures/fhir_measure_library.json");
    library = MeasureTestHelper.createFhirResourceFromJson(fhirLibraryJson, Library.class);
    effectiveDataRequirements =
        convertToFhirR5Resource(
            org.hl7.fhir.r5.model.Library.class,
            getStringFromTestResource("/humanReadable/effective-data-requirements.json"));
    effectiveDataRequirements.setId("effective-data-requirements");
    humanReadable = getStringFromTestResource("/humanReadable/humanReadable_test");
  }

  @Test
  public void testCreateMeasureBundle() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);
    doAnswer(
            invocation -> {
              Object[] args = invocation.getArguments();
              Map<String, Library> includedLibraries = (Map<String, Library>) args[1];
              includedLibraries.put("test", new Library());
              return null;
            })
        .when(libraryService)
        .getIncludedLibraries(
            anyString(),
            anyMap(),
            anyString(),
            any(CqlCompilerException.ErrorSeverity.class),
            anyString());

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle.getEntry().size(), is(3));
    assertThat(bundle.getType(), is(equalTo(Bundle.BundleType.TRANSACTION)));

    // effective data requirements stay filtered to the measure's populations, SDEs, stratifiers
    ArgumentCaptor<CqlLibraryDetails> effectiveDrDetails =
        ArgumentCaptor.forClass(CqlLibraryDetails.class);
    verify(elmTranslatorClient)
        .getEffectiveDataRequirements(
            effectiveDrDetails.capture(),
            eq(true),
            eq("token"),
            eq(CqlCompilerException.ErrorSeverity.Error));
    assertThat(effectiveDrDetails.getValue().getExpressions(), is(Set.of("ipp", "denom", "num")));

    org.hl7.fhir.r4.model.Measure measureResource =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntry().get(0).getResource();
    assertThat(madieMeasure.getCqlLibraryName(), is(equalTo(measureResource.getName())));
    assertThat(measureResource.getContained(), is(notNullValue()));
    assertThat(
        madieMeasure.getMeasureMetaData().getGuidance(),
        is(equalTo(measureResource.getGuidance())));

    Library measureLibrary = (Library) bundle.getEntry().get(1).getResource();
    assertThat(measureLibrary.getName(), is(equalTo(madieMeasure.getCqlLibraryName())));
    assertThat(measureLibrary.getContent(), is(notNullValue()));
    assertThat(measureLibrary.getContent().size(), is(equalTo(2)));
    assertThat(
        measureLibrary.getPublisher(),
        is(equalTo(madieMeasure.getMeasureMetaData().getSteward().getName())));
    Bundle.BundleEntryRequestComponent measureEntryRequest = bundle.getEntry().get(0).getRequest();
    assertThat(
        measureEntryRequest.getUrl(), is(equalTo("Measure/" + madieMeasure.getCqlLibraryName())));
    assertThat(measureEntryRequest.getMethod(), is(equalTo(Bundle.HTTPVerb.POST)));

    Bundle.BundleEntryRequestComponent libraryEntryRequest = bundle.getEntry().get(1).getRequest();
    assertThat(
        libraryEntryRequest.getUrl(), is(equalTo("Library/" + madieMeasure.getCqlLibraryName())));
    assertThat(libraryEntryRequest.getMethod(), is(equalTo(Bundle.HTTPVerb.POST)));
  }

  @Test
  void createMeasureBundlePreservesExternalLibraryDependenciesInBothLocations() {
    String translatorResponse =
        """
        {
          "resourceType": "Library",
          "status": "active",
          "relatedArtifact": [
            {"type": "depends-on", "display": "Library CQMConcepts", "resource": "Library/CQMConcepts|0.6.000"},
            {"type": "depends-on", "display": "Library FHIRHelpers", "resource": "http://hl7.org/fhir/uv/cql/Library/FHIRHelpers|4.0.1"}
          ]
        }
        """;
    RestTemplate translatorRestTemplate = mock(RestTemplate.class);
    ElmTranslatorClientConfig config = mock(ElmTranslatorClientConfig.class);
    when(config.getCqlElmServiceBaseUrl()).thenReturn("http://translator");
    when(config.getEffectiveDataRequirementsDataUri()).thenReturn("/effective-data-requirements");
    when(config.getMadieUrl()).thenReturn("http://localhost:9000");
    when(translatorRestTemplate.exchange(
            any(URI.class), eq(HttpMethod.PUT), any(HttpEntity.class), eq(String.class)))
        .thenReturn(ResponseEntity.ok(translatorResponse));
    ElmTranslatorClient realClient =
        new ElmTranslatorClient(config, translatorRestTemplate, FhirContext.forR5Cached());
    LibraryTranslatorService realLibraryTranslator =
        new LibraryTranslatorService(
            new LibraryCqlVisitorFactory(),
            realClient,
            new ExternalLibraryResourceMapper(FhirContext.forR4Cached()));
    MeasureBundleService bundleService =
        new MeasureBundleService(
            measureTranslatorService,
            realLibraryTranslator,
            libraryService,
            realClient,
            humanReadableService);
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    Bundle bundle =
        bundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Info);
    String serialized = FhirContext.forR4Cached().newJsonParser().encodeResourceToString(bundle);
    Bundle parsed =
        FhirContext.forR4Cached().newJsonParser().parseResource(Bundle.class, serialized);
    org.hl7.fhir.r4.model.Measure measureEntry =
        (org.hl7.fhir.r4.model.Measure) parsed.getEntry().get(0).getResource();
    Library containedLibrary =
        measureEntry.getContained().stream()
            .filter(resource -> "effective-data-requirements".equals(resource.getIdPart()))
            .map(Library.class::cast)
            .findFirst()
            .orElseThrow();
    Library standaloneLibrary = (Library) parsed.getEntry().get(1).getResource();
    List<String> expected =
        List.of(
            "http://localhost:9000/Library/CQMConcepts|0.6.000",
            "http://hl7.org/fhir/uv/cql/Library/FHIRHelpers|4.0.1");

    assertThat(
        containedLibrary.getRelatedArtifact().stream().map(RelatedArtifact::getResource).toList(),
        is(equalTo(expected)));
    assertThat(
        standaloneLibrary.getRelatedArtifact().stream().map(RelatedArtifact::getResource).toList(),
        is(equalTo(expected)));
  }

  @Test
  public void testCreateMeasureBundleForCompositeMeasure() {
    madieMeasure.getMeasureMetaData().setComposite(true);
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    // composite measure bundle should only have 1 entry (measure only, no libraries)
    assertThat(bundle.getEntry().size(), is(1));
    assertThat(bundle.getType(), is(equalTo(Bundle.BundleType.TRANSACTION)));

    org.hl7.fhir.r4.model.Measure measureResource =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntry().get(0).getResource();
    assertThat(madieMeasure.getCqlLibraryName(), is(equalTo(measureResource.getName())));

    Bundle.BundleEntryRequestComponent measureEntryRequest = bundle.getEntry().get(0).getRequest();
    assertThat(
        measureEntryRequest.getUrl(), is(equalTo("Measure/" + madieMeasure.getCqlLibraryName())));
    assertThat(measureEntryRequest.getMethod(), is(equalTo(Bundle.HTTPVerb.POST)));
  }

  @Test
  void testSerializedMeasureBundleContainsLinkIds() throws Exception {
    madieMeasure =
        MeasureTestHelper.createMadieMeasureFromJson(
            getStringFromTestResource("/measures/madie_ratio_measure.json"));
    madieMeasure.getMeasureMetaData().setComposite(true);
    Group group = madieMeasure.getGroups().get(0);
    group.setDisplayId("Group_1");
    group.setComponents(List.of());
    madieMeasure.setSupplementalData(
        List.of(DefDescPair.builder().id("sde-id").definition("SDE One").build()));
    madieMeasure.setRiskAdjustments(
        List.of(DefDescPair.builder().id("rav-id").definition("RAV One").build()));
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenAnswer(
            invocation ->
                new MeasureTranslatorService()
                    .createFhirMeasureForMadieMeasure(invocation.getArgument(0)));
    when(humanReadableService.generateMeasureHumanReadable(any(), anyString()))
        .thenReturn("<div xmlns=\"http://www.w3.org/1999/xhtml\">Measure</div>");

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_EXPORT,
            "token",
            CqlCompilerException.ErrorSeverity.Error);
    String json = FhirContext.forR4().newJsonParser().encodeResourceToString(bundle);
    JsonNode measureJson = new ObjectMapper().readTree(json).path("entry").get(0).path("resource");
    JsonNode groupJson = measureJson.path("group").get(0);
    assertThat(groupJson.path("id").asText(), is("Group_1"));
    assertJsonLinkId(groupJson, UriConstants.CqfMeasures.GROUP_LINK_ID_URI, group.getId());
    for (int index = 0; index < group.getPopulations().size(); index++) {
      JsonNode populationJson = groupJson.path("population").get(index);
      Population population = group.getPopulations().get(index);
      assertThat(populationJson.path("id").asText(), is(population.getDisplayId()));
      assertJsonLinkId(
          populationJson, UriConstants.CqfMeasures.POPULATION_LINK_ID_URI, population.getId());
    }
    JsonNode observationJson = groupJson.path("population").get(group.getPopulations().size());
    assertJsonLinkId(
        observationJson,
        UriConstants.CqfMeasures.POPULATION_LINK_ID_URI,
        group.getMeasureObservations().get(0).getId());
    for (int index = 0; index < group.getStratifications().size(); index++) {
      assertJsonLinkId(
          groupJson.path("stratifier").get(index),
          UriConstants.CqfMeasures.STRATIFIER_LINK_ID_URI,
          group.getStratifications().get(index).getId());
    }
    assertJsonLinkId(
        measureJson.path("supplementalData").get(0),
        UriConstants.CqfMeasures.SUPPLEMENTAL_DATA_LINK_ID_URI,
        "sde-id");
    assertJsonLinkId(
        measureJson.path("supplementalData").get(1),
        UriConstants.CqfMeasures.SUPPLEMENTAL_DATA_LINK_ID_URI,
        "rav-id");
  }

  private void assertJsonLinkId(JsonNode element, String url, String expectedId) {
    List<JsonNode> extensions =
        element
            .withArray("extension")
            .valueStream()
            .filter(extension -> url.equals(extension.path("url").asText()))
            .toList();
    Assertions.assertEquals(1, extensions.size());
    Assertions.assertEquals(expectedId, extensions.get(0).path("valueString").asText());
  }

  @Test
  public void testCreateMeasureBundleWhenIncludedLibraryNotFound() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    doThrow(new CqlLibraryNotFoundException("FHIRHelpers", "4.0.001"))
        .when(libraryService)
        .getIncludedLibraries(
            anyString(),
            any(),
            anyString(),
            any(CqlCompilerException.ErrorSeverity.class),
            anyString());
    Exception exception =
        Assertions.assertThrows(
            CqlLibraryNotFoundException.class,
            () ->
                measureBundleService.createMeasureBundle(
                    madieMeasure,
                    mock(Principal.class),
                    BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
                    "token",
                    CqlCompilerException.ErrorSeverity.Error));

    assertThat(
        exception.getMessage(),
        is(equalTo("Cannot find a CQL Library with name: FHIRHelpers, version: 4.0.001")));
  }

  @Test
  public void testCreateMeasureBundleForExport() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    doAnswer(
            invocation -> {
              Object[] args = invocation.getArguments();
              Map<String, Library> includedLibraries = (Map<String, Library>) args[1];
              includedLibraries.put("test", new Library());
              return null;
            })
        .when(libraryService)
        .getIncludedLibraries(
            anyString(),
            anyMap(),
            anyString(),
            any(CqlCompilerException.ErrorSeverity.class),
            anyString());

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Info)))
        .thenReturn(effectiveDataRequirements);

    when(humanReadableService.generateMeasureHumanReadable(any(Resource.class), anyString()))
        .thenReturn(humanReadable);
    when(humanReadableService.generateLibraryHumanReadable(
            any(org.hl7.fhir.r4.model.Library.class)))
        .thenReturn("<div>test narrative</div>");

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_EXPORT,
            "token",
            CqlCompilerException.ErrorSeverity.Info);

    assertThat(bundle.getEntry().size(), is(3));
    assertThat(bundle.getType(), is(equalTo(Bundle.BundleType.TRANSACTION)));

    org.hl7.fhir.r4.model.Measure measureResource =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntry().get(0).getResource();
    assertThat(madieMeasure.getCqlLibraryName(), is(equalTo(measureResource.getName())));
    assertThat(
        madieMeasure.getMeasureMetaData().getGuidance(),
        is(equalTo(measureResource.getGuidance())));

    var r4Measure = (org.hl7.fhir.r4.model.Measure) bundle.getEntry().get(0).getResource();
    Library r4MeasureLibrary = (Library) bundle.getEntry().get(1).getResource();

    assertThat(r4MeasureLibrary.getName(), is(equalTo(madieMeasure.getCqlLibraryName())));
    // assert effective DR
    assertThat(r4Measure.getContained().size(), is(equalTo(1)));
    assertThat(r4Measure.getContained().get(0).getId(), is(equalTo("effective-data-requirements")));

    // assert narrative text
    assertThat(r4Measure.getText().getStatus().getDisplay(), is(equalTo("Extensions")));
    assertThat(r4Measure.getText().getDivAsString(), is(notNullValue()));
    assertThat(
        r4Measure.getExtension().get(0).getUrl(),
        is(equalTo(UriConstants.CqfMeasures.EFFECTIVE_DATA_REQUIREMENT_URL)));
    assertThat(r4MeasureLibrary.getText().getStatus().getDisplay(), is(equalTo("Extensions")));
    assertThat(
        r4MeasureLibrary.getText().getDivAsString(),
        is(equalTo("<div xmlns=\"http://www.w3.org/1999/xhtml\">test narrative</div>")));
    assertThat(
        r4MeasureLibrary.getPublisher(),
        is(equalTo(madieMeasure.getMeasureMetaData().getSteward().getName())));
  }

  @Test
  public void createMeasureBundleConvertsRelatedArtifactFieldsToMarkdown() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    RelatedArtifact artifact = new RelatedArtifact();
    artifact.setCitation("<p><strong>Plain text citation</strong></p>");
    artifact.setDisplay("<p><strong>Plain text display</strong></p>");
    measure.addRelatedArtifact(artifact);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    org.hl7.fhir.r4.model.Measure measureResource =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntry().get(0).getResource();

    assertThat(
        measureResource.getRelatedArtifact().get(0).getCitation().trim(),
        is(equalTo("**Plain text citation**")));
    assertThat(
        measureResource.getRelatedArtifact().get(0).getDisplay().trim(),
        is(equalTo("**Plain text display**")));
  }

  @Test
  public void createMeasureBundleCarriesDataAbsentReasonsForCopyrightAndDisclaimer() {
    madieMeasure.getMeasureMetaData().setComposite(true);
    addDataAbsentReason(measure.getCopyrightElement());
    addDataAbsentReason(measure.getDisclaimerElement());
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    org.hl7.fhir.r4.model.Measure bundledMeasure =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntryFirstRep().getResource();
    assertDataAbsentReason(bundledMeasure.getCopyrightElement());
    assertDataAbsentReason(bundledMeasure.getDisclaimerElement());
  }

  @Test
  public void createMeasureBundleConvertsCopyrightAndDisclaimerValuesToMarkdown() {
    madieMeasure.getMeasureMetaData().setComposite(true);
    measure.setCopyright("<p><strong>Copyright</strong></p>");
    measure.setDisclaimer("<p><em>Disclaimer</em></p>");
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    org.hl7.fhir.r4.model.Measure bundledMeasure =
        (org.hl7.fhir.r4.model.Measure) bundle.getEntryFirstRep().getResource();
    assertThat(bundledMeasure.getCopyright().trim(), is(equalTo("**Copyright**")));
    assertThat(bundledMeasure.getDisclaimer().trim(), is(equalTo("*Disclaimer*")));
  }

  private void addDataAbsentReason(MarkdownType element) {
    element.setValue(null);
    element.addExtension(UriConstants.CqfMeasures.DATA_ABSENT_REASON_URI, new CodeType("unknown"));
  }

  private void assertDataAbsentReason(MarkdownType element) {
    assertThat(element.hasValue(), is(false));
    assertThat(element.getExtension().size(), is(1));
    Extension extension = element.getExtensionFirstRep();
    assertThat(extension.getUrl(), is(UriConstants.CqfMeasures.DATA_ABSENT_REASON_URI));
    assertThat(((CodeType) extension.getValue()).getValue(), is("unknown"));
  }

  @Test
  public void testCreateMeasureBundleWithMeasureDefinitionExtension() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add measure definition extension
    Extension measureDefExt = new Extension(UriConstants.CqfMeasures.MEASURE_DEFINITION_EXT_URI);
    Extension innerExt1 = new Extension("key", new StringType("value"));
    Extension innerExt2 =
        new Extension("description", new StringType("<p><strong>Test</strong></p>"));
    measureDefExt.addExtension(innerExt1);
    measureDefExt.addExtension(innerExt2);
    measure.addExtension(measureDefExt);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateMeasureBundleWithGroupStratifiers() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add stratifiers to group
    org.hl7.fhir.r4.model.Measure.MeasureGroupComponent group =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupComponent();
    org.hl7.fhir.r4.model.Measure.MeasureGroupStratifierComponent stratifier =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupStratifierComponent();
    stratifier.setDescription("<p><strong>Stratifier Description</strong></p>");
    group.addStratifier(stratifier);
    measure.addGroup(group);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateMeasureBundleWithRateAggregationExtension() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add group with rate aggregation extension
    org.hl7.fhir.r4.model.Measure.MeasureGroupComponent group =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupComponent();
    Extension rateAggExt = new Extension(UriConstants.CqfMeasures.RATE_AGGREGATION_URI);
    rateAggExt.setValue(new StringType("<p><strong>Rate Aggregation</strong></p>"));
    group.addExtension(rateAggExt);
    measure.addGroup(group);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateMeasureBundleWithImprovementNotationExtension() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add group with improvement notation extension
    org.hl7.fhir.r4.model.Measure.MeasureGroupComponent group =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupComponent();
    Extension improvementExt =
        new Extension(UriConstants.CqfMeasures.IMPROVEMENT_NOTATION_GUIDANCE_URI);
    improvementExt.setValue(new MarkdownType("<p><strong>Improvement Notation</strong></p>"));
    group.addExtension(improvementExt);
    measure.addGroup(group);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateMeasureBundleWithSupplementalData() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add supplemental data
    org.hl7.fhir.r4.model.Measure.MeasureSupplementalDataComponent suppData =
        new org.hl7.fhir.r4.model.Measure.MeasureSupplementalDataComponent();
    suppData.setDescription("<p><strong>Supplemental Data Description</strong></p>");
    measure.addSupplementalData(suppData);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateMeasureBundleWithPopulations() {
    when(measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure))
        .thenReturn(measure);

    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    when(elmTranslatorClient.getEffectiveDataRequirements(
            any(CqlLibraryDetails.class),
            anyBoolean(),
            anyString(),
            eq(CqlCompilerException.ErrorSeverity.Error)))
        .thenReturn(effectiveDataRequirements);

    // Add group with populations
    org.hl7.fhir.r4.model.Measure.MeasureGroupComponent group =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupComponent();
    org.hl7.fhir.r4.model.Measure.MeasureGroupPopulationComponent population =
        new org.hl7.fhir.r4.model.Measure.MeasureGroupPopulationComponent();
    population.setDescription("<p><strong>Population Description</strong></p>");
    group.addPopulation(population);
    measure.addGroup(group);

    Bundle bundle =
        measureBundleService.createMeasureBundle(
            madieMeasure,
            mock(Principal.class),
            BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION,
            "token",
            CqlCompilerException.ErrorSeverity.Error);

    assertThat(bundle, is(notNullValue()));
  }

  @Test
  public void testCreateCqlLibraryForMadieMeasure() {
    CqlLibraryDto result = measureBundleService.createCqlLibraryDtoForMadieMeasure(madieMeasure);

    assertThat(result, is(notNullValue()));
    assertThat(result.getId(), is(equalTo(madieMeasure.getCqlLibraryName())));
    assertThat(result.getCqlLibraryName(), is(equalTo(madieMeasure.getCqlLibraryName())));
    assertThat(result.getVersion(), is(equalTo(madieMeasure.getVersion().toString())));
    assertThat(result.getCql(), is(equalTo(madieMeasure.getCql())));
  }

  @Test
  public void testGetMeasureLibraryResourceForMadieMeasure() {
    when(libraryTranslatorService.convertToFhirLibrary(
            any(CqlLibraryDto.class), anyString(), anyString()))
        .thenReturn(library);

    Library result =
        measureBundleService.getMeasureLibraryResourceForMadieMeasure(
            madieMeasure, BundleUtil.MEASURE_BUNDLE_TYPE_EXPORT, "token");

    assertThat(result, is(notNullValue()));
  }
}
