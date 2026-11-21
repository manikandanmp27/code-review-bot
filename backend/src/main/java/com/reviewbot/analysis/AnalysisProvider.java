package com.reviewbot.analysis;

import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.analysis.model.AnalysisResult;

public interface AnalysisProvider {

    AnalysisResult analyzeChunk(AnalysisRequest request);
}
