package gov.cms.madie.madiefhirservice.utils;

import gov.cms.madie.models.common.ModelType;
import gov.cms.madie.models.measure.Measure;
import gov.cms.madie.models.measure.TestCase;
import org.apache.commons.lang3.StringUtils;

public class ExportFileNamesUtil {

  public static String getExportFileName(Measure measure) {
    if (ModelType.QDM_5_6.getValue().equalsIgnoreCase(measure.getModel())) {
      return measure.getEcqmTitle().trim() + "-v" + measure.getVersion() + "-" + measure.getModel();
    }
    return measure.getEcqmTitle().trim() + "-v" + measure.getVersion() + "-FHIR";
  }

  public static String getTestCaseExportFileName(Measure measure, TestCase testCase) {
    if (StringUtils.isEmpty(testCase.getSeries())) {
      return testCase.getPatientId()
          + "/"
          + measure.getEcqmTitle()
          + "-v"
          + measure.getVersion().toString()
          + "-"
          + testCase.getTitle().replaceAll("\\s", "");
    } else {
      return testCase.getPatientId()
          + "/"
          + measure.getEcqmTitle()
          + "-v"
          + measure.getVersion().toString()
          + "-"
          + testCase.getSeries().replaceAll("\\s", "")
          + "-"
          + testCase.getTitle().replaceAll("\\s", "");
    }
  }

  public static String getTestCaseExportZipName(Measure measure) {
    return measure.getEcqmTitle()
        + "-v"
        + measure.getVersion().toString()
        + "-"
        + measure.getModel()
        + "-TestCases";
  }
}
