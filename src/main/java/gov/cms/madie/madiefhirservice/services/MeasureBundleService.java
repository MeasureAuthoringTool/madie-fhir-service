package gov.cms.madie.madiefhirservice.services;

import gov.cms.madie.madiefhirservice.constants.UriConstants;
import gov.cms.madie.madiefhirservice.dto.CqlLibraryDetails;
import gov.cms.madie.madiefhirservice.utils.*;
import gov.cms.madie.models.dto.CqlLibraryDto;
import gov.cms.madie.models.measure.Measure;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.collections4.CollectionUtils;
import org.cqframework.cql.cql2elm.CqlCompilerException;
import org.hl7.fhir.convertors.advisors.impl.BaseAdvisor_40_50;
import org.hl7.fhir.convertors.conv40_50.VersionConvertor_40_50;
import org.hl7.fhir.r4.model.*;
import org.hl7.fhir.r5.model.Enumerations;
import org.hl7.fhir.r5.model.ParameterDefinition;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MeasureBundleService {
  private final MeasureTranslatorService measureTranslatorService;
  private final LibraryTranslatorService libraryTranslatorService;
  private final LibraryService libraryService;
  private final ElmTranslatorClient elmTranslatorClient;
  private final HumanReadableService humanReadableService;

  /**
   * Creates measure bundle that contains measure, main library, and included libraries resources
   */
  public Bundle createMeasureBundle(
      Measure madieMeasure,
      Principal principal,
      String bundleType,
      String accessToken,
      CqlCompilerException.ErrorSeverity errorSeverity) {
    log.info(
        "Generating measure bundle of type [{}] for measure {}", bundleType, madieMeasure.getId());
    madieMeasure.setCql(CqlFormatter.formatCql(madieMeasure.getCql(), principal));

    log.info("CQL formatting completed successfully for measure {}", madieMeasure.getId());
    org.hl7.fhir.r4.model.Measure measureForHR =
        measureTranslatorService.createFhirMeasureForMadieMeasure(madieMeasure);
    Set<String> expressions = getExpressions(measureForHR);
    org.hl7.fhir.r4.model.Measure measureForExport =
        convertRichTextToMarkdownForMeasure(measureForHR);

    log.info(
        "Mapping of MADiE measure to FHIR measure completed successfully {}", madieMeasure.getId());
    // Bundle entry for Measure resource
    Bundle.BundleEntryComponent measureEntryComponent =
        FhirResourceHelpers.getBundleEntryComponent(measureForExport, "Transaction");
    Bundle bundle =
        new Bundle().setType(Bundle.BundleType.TRANSACTION).addEntry(measureEntryComponent);
    log.info("Measure bundle entry created successfully {}", madieMeasure.getId());
    // skip included libraries and effective data requirements for composite measure
    if (!madieMeasure.getMeasureMetaData().isComposite()) {
      // Bundle entries for all the library resources of a MADiE Measure
      List<Bundle.BundleEntryComponent> libraryEntryComponents =
          createBundleComponentsForLibrariesOfMadieMeasure(
              madieMeasure, bundleType, errorSeverity, accessToken);
      libraryEntryComponents.forEach(bundle::addEntry);
      log.info("Included library components created successfully {}", madieMeasure.getId());

      CqlLibraryDetails libraryDetails =
          CqlLibraryDetails.builder()
              .libraryName(madieMeasure.getCqlLibraryName())
              .cql(madieMeasure.getCql())
              .expressions(expressions)
              .build();
      // get effective DataRequirements
      log.info("Getting effective data requirements for measure: {}", madieMeasure.getId());
      org.hl7.fhir.r5.model.Library effectiveDataRequirements =
          elmTranslatorClient.getEffectiveDataRequirements(
              libraryDetails, true, accessToken, errorSeverity);

      sortParameters(madieMeasure, effectiveDataRequirements);
      addEffectiveDataRequirementsToMeasure(measureForHR, effectiveDataRequirements);
      addEffectiveDataRequirementsToMeasure(measureForExport, effectiveDataRequirements);
      // set narrative to measure library
      var measureLibrary =
          (org.hl7.fhir.r4.model.Library) ResourceUtils.getResource(bundle, "Library");
      String libraryHr = humanReadableService.generateLibraryHumanReadable(measureLibrary);
      setNarrativeText(measureLibrary, libraryHr);
    }
    if (!BundleUtil.MEASURE_BUNDLE_TYPE_CALCULATION.equals(bundleType)) {
      // get human-readable for measure
      String humanReadable =
          humanReadableService.generateMeasureHumanReadable(measureForHR, madieMeasure.getId());
      // set narrative and effective DataRequirements to measure
      setNarrativeText(measureForExport, humanReadable);
    }
    return bundle;
  }

  /**
   * Collects BundleEntryComponents for main measure library and included libraries
   *
   * @param madieMeasure instance of MADiE Measure
   * @return list of Library BundleEntryComponents
   */
  public List<Bundle.BundleEntryComponent> createBundleComponentsForLibrariesOfMadieMeasure(
      Measure madieMeasure,
      final String bundleType,
      CqlCompilerException.ErrorSeverity errorSeverity,
      final String accessToken) {
    Library library =
        getMeasureLibraryResourceForMadieMeasure(madieMeasure, bundleType, accessToken);
    if (madieMeasure.getMeasureMetaData().getSteward() != null) {
      library.setPublisher(madieMeasure.getMeasureMetaData().getSteward().getName());
    }
    Bundle.BundleEntryComponent mainLibraryBundleComponent =
        FhirResourceHelpers.getBundleEntryComponent(library, "Transaction");
    Map<String, Library> includedLibraryMap = new HashMap<>();
    libraryService.getIncludedLibraries(
        madieMeasure.getCql(), includedLibraryMap, bundleType, errorSeverity, accessToken);
    List<Bundle.BundleEntryComponent> libraryBundleComponents =
        includedLibraryMap.values().stream()
            .map((lib) -> FhirResourceHelpers.getBundleEntryComponent(lib, "Transaction"))
            .collect(Collectors.toList());
    // add main library first in the list
    libraryBundleComponents.add(0, mainLibraryBundleComponent);
    return libraryBundleComponents;
  }

  /**
   * Creates the logic Library resource for the main library of a MADiE Measure. Like included
   * libraries, it is not filtered by usage, so its relatedArtifact lists every declared value set
   * and code system. Only the effective data requirements contained in the Measure are filtered.
   *
   * @param madieMeasure -> instance of MADiE measure
   * @param bundleType -> type of bundle being built
   * @param accessToken -> okta token
   * @return library- r4 library
   */
  public Library getMeasureLibraryResourceForMadieMeasure(
      Measure madieMeasure, String bundleType, String accessToken) {
    log.info("Preparing Measure library resource for measure: {}", madieMeasure.getId());
    CqlLibraryDto cqlLibraryDto = createCqlLibraryDtoForMadieMeasure(madieMeasure);
    return libraryTranslatorService.convertToFhirLibrary(cqlLibraryDto, bundleType, accessToken);
  }

  /**
   * Creates CqlLibrary resource for main library of MADiE Measure this will most likely go in
   * measure service once we have main library for measure
   *
   * @param madieMeasure instance of MADiE Measure
   * @return CqlLibrary
   */
  public CqlLibraryDto createCqlLibraryDtoForMadieMeasure(Measure madieMeasure) {
    return CqlLibraryDto.builder()
        .id(madieMeasure.getCqlLibraryName())
        .cqlLibraryName(madieMeasure.getCqlLibraryName())
        .version(madieMeasure.getVersion().toString())
        .description(madieMeasure.getCqlLibraryName())
        .cql(madieMeasure.getCql())
        .elmJson(madieMeasure.getElmJson())
        .elmXml(madieMeasure.getElmXml())
        .build();
  }

  private void setNarrativeText(DomainResource resource, String humanReadable) {
    Narrative narrative = new Narrative();
    narrative.setStatus(Narrative.NarrativeStatus.EXTENSIONS);

    narrative.setDivAsString(humanReadable);
    resource.setText(narrative);
  }

  private void addEffectiveDataRequirementsToMeasure(
      org.hl7.fhir.r4.model.Measure measure,
      org.hl7.fhir.r5.model.Library effectiveDataRequirements) {
    var versionConvertor_40_50 = new VersionConvertor_40_50(new BaseAdvisor_40_50());
    org.hl7.fhir.r4.model.Library r4EffectiveDataRequirements =
        (org.hl7.fhir.r4.model.Library)
            versionConvertor_40_50.convertResource(effectiveDataRequirements);

    measure.addContained(r4EffectiveDataRequirements);
    Extension extension =
        new Extension()
            .setUrl(UriConstants.CqfMeasures.EFFECTIVE_DATA_REQUIREMENT_URL)
            .setValue(new CanonicalType("#effective-data-requirements"));
    measure.getExtension().add(extension);
  }

  private void sortParameters(
      Measure madieMeasure, org.hl7.fhir.r5.model.Library effectiveDataRequirements) {
    List<String> suppDataDefs =
        madieMeasure.getSupplementalData().stream()
            .map((s) -> s.getDefinition())
            .collect(Collectors.toList());
    List<String> riskAdjDefs =
        madieMeasure.getRiskAdjustments().stream()
            .map((s) -> s.getDefinition())
            .collect(Collectors.toList());
    List<String> strats = new ArrayList<String>();
    if (madieMeasure.getGroups() != null) {
      madieMeasure.getGroups().stream()
          .forEach(
              (g) -> {
                if (CollectionUtils.isNotEmpty(g.getStratifications())) {
                  strats.addAll(
                      g.getStratifications().stream()
                          .map(s -> s.getCqlDefinition())
                          .collect(Collectors.toList()));
                }
              });
    }

    Collections.sort(
        effectiveDataRequirements.getParameter(),
        new Comparator<ParameterDefinition>() {

          @Override
          public int compare(ParameterDefinition o1, ParameterDefinition o2) {

            int ord1 = determineOrd(o1, suppDataDefs, riskAdjDefs, strats);
            int ord2 = determineOrd(o2, suppDataDefs, riskAdjDefs, strats);

            int result = ord1 - ord2;
            return result;
          }
        });
  }

  private int determineOrd(
      ParameterDefinition paramDef,
      List<String> suppDataDefs,
      List<String> riskAdjDefs,
      List<String> strats) {
    int result = 1; // default = 1

    // if paramDef is a period, then ord = 0
    if (paramDef != null
        && paramDef.getType() != null
        && paramDef.getType().toCode().equals(Enumerations.FHIRTypes.PERIOD.toCode())) {
      result = 0;
    }
    // if paramDef is a supp data then ord = 2
    if (paramDef != null && suppDataDefs.contains(paramDef.getName())) {
      result = 2;
    }

    // if paramDef is a risk adjustment data then ord = 3
    if (paramDef != null && riskAdjDefs.contains(paramDef.getName())) {
      result = 3;
    }

    // if paramDef is a stratification data then ord = 4
    if (paramDef != null && strats.contains(paramDef.getName())) {
      result = 4;
    }

    // if paramDef is anything else then ord = 1
    return result;
  }

  private Set<String> getExpressions(org.hl7.fhir.r4.model.Measure r5Measure) {
    Set<String> expressionSet = new HashSet<>();
    r5Measure
        .getSupplementalData()
        .forEach(supData -> expressionSet.add(supData.getCriteria().getExpression()));
    r5Measure
        .getGroup()
        .forEach(
            groupMember -> {
              groupMember
                  .getPopulation()
                  .forEach(
                      population -> expressionSet.add(population.getCriteria().getExpression()));
              groupMember
                  .getStratifier()
                  .forEach(
                      stratifier -> expressionSet.add(stratifier.getCriteria().getExpression()));
            });
    return expressionSet;
  }

  /**
   * Converts rich text fields in a Measure resource to Markdown format
   *
   * @param measure the Measure resource to convert
   * @return a new Measure resource with rich text fields converted to markdown
   */
  private org.hl7.fhir.r4.model.Measure convertRichTextToMarkdownForMeasure(
      org.hl7.fhir.r4.model.Measure measure) {
    // Create a deep copy of the measure
    org.hl7.fhir.r4.model.Measure newMeasure = measure.copy();
    convertExtensionOrValueToMarkdown(
        measure.getCopyrightElement(), newMeasure.getCopyrightElement());
    convertExtensionOrValueToMarkdown(
        measure.getDisclaimerElement(), newMeasure.getDisclaimerElement());
    newMeasure
        .setDescription(RichTextUtil.toMarkDown(measure.getDescription()))
        .setTitle(RichTextUtil.toMarkDown(measure.getTitle()))
        .setRationale(RichTextUtil.toMarkDown(measure.getRationale()))
        .setPurpose(RichTextUtil.toMarkDown(measure.getPurpose()))
        .setUsage(RichTextUtil.toMarkDown(measure.getUsage()))
        .setClinicalRecommendationStatement(
            RichTextUtil.toMarkDown(measure.getClinicalRecommendationStatement()));
    if (CollectionUtils.isNotEmpty(newMeasure.getGroup())) {
      newMeasure
          .getGroup()
          .forEach(
              group -> {
                group.setDescription(RichTextUtil.toMarkDown(group.getDescription()));
                if (CollectionUtils.isNotEmpty(group.getPopulation())) {
                  group
                      .getPopulation()
                      .forEach(
                          population -> {
                            population.setDescription(
                                RichTextUtil.toMarkDown(population.getDescription()));
                          });
                }
                if (CollectionUtils.isNotEmpty(group.getStratifier())) {
                  group
                      .getStratifier()
                      .forEach(
                          stratifier -> {
                            stratifier.setDescription(
                                RichTextUtil.toMarkDown(stratifier.getDescription()));
                          });
                }
                if (CollectionUtils.isNotEmpty(group.getExtension())) {
                  group
                      .getExtension()
                      .forEach(
                          extension -> {
                            if (extension
                                .getUrl()
                                .equals(UriConstants.CqfMeasures.RATE_AGGREGATION_URI)) {
                              String markDown =
                                  RichTextUtil.toMarkDown(String.valueOf(extension.getValue()));
                              extension.setValue(new StringType(markDown));
                            } else if (extension
                                .getUrl()
                                .equals(
                                    UriConstants.CqfMeasures.IMPROVEMENT_NOTATION_GUIDANCE_URI)) {
                              String markDown =
                                  RichTextUtil.toMarkDown(String.valueOf(extension.getValue()));
                              extension.setValue(new MarkdownType(markDown));
                            }
                          });
                }
              });
    }
    if (CollectionUtils.isNotEmpty(newMeasure.getSupplementalData())) {
      newMeasure
          .getSupplementalData()
          .forEach(
              supplementalData -> {
                supplementalData.setDescription(
                    RichTextUtil.toMarkDown(supplementalData.getDescription()));
              });
    }
    if (CollectionUtils.isNotEmpty(newMeasure.getRelatedArtifact())) {
      newMeasure
          .getRelatedArtifact()
          .forEach(
              ra -> {
                ra.setCitation(RichTextUtil.toMarkDown(ra.getCitation()));
                ra.setDisplay(RichTextUtil.toMarkDown(ra.getDisplay()));
              });
    }
    if (CollectionUtils.isNotEmpty(newMeasure.getExtension())) {
      newMeasure
          .getExtension()
          .forEach(
              ext -> {
                if (ext.getUrl().equals(UriConstants.CqfMeasures.MEASURE_DEFINITION_EXT_URI)) {
                  String markDown =
                      RichTextUtil.toMarkDown(String.valueOf(ext.getExtension().get(1).getValue()));
                  ext.getExtension().get(1).setValue(new MarkdownType(markDown));
                }
              });
    }

    return newMeasure;
  }

  private void convertExtensionOrValueToMarkdown(MarkdownType source, MarkdownType target) {
    if (source.hasExtension()) {
      target.setExtension(source.getExtension());
    } else if (source.hasValue()) {
      target.setValue(RichTextUtil.toMarkDown(source.getValue()));
    }
  }
}
