package edu.utem.ftmk.foodallergen

import android.app.Dialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * BITP 3453 Mobile Application Development
 * Semester 1, 2025/2026
 *
 * @author Emaliana Kasmuri, FTMK, UTeM
 *
 * Purpose:
 * Dashboard Fragment - Displays all model metrics side-by-side in comparison tables
 * for easy comparative analysis across all models.
 */
class DashboardFragment : Fragment() {

    // 9 standard allergen categories
    private val allAllergens = listOf(
        "milk", "egg", "peanut", "tree nut", "wheat", "soy", "fish", "shellfish", "sesame"
    )

    // Allergen keyword mapping for hallucination detection
    private val allergenKeywords = mapOf(
        "milk" to listOf("milk", "cream", "butter", "cheese", "whey", "casein", "lactose", "dairy", "yogurt", "ghee", "curd", "buttermilk"),
        "egg" to listOf("egg", "albumin", "mayonnaise", "meringue", "ovum", "lysozyme", "ovalbumin"),
        "peanut" to listOf("peanut", "groundnut", "arachis", "monkey nut"),
        "tree nut" to listOf("almond", "walnut", "cashew", "pecan", "pistachio", "hazelnut", "macadamia", "brazil nut", "chestnut", "nut", "praline", "marzipan", "nougat"),
        "wheat" to listOf("wheat", "flour", "gluten", "semolina", "durum", "spelt", "bulgur", "couscous", "bread", "pasta", "noodle", "cereal", "bran", "starch"),
        "soy" to listOf("soy", "soya", "tofu", "edamame", "miso", "tempeh", "lecithin"),
        "fish" to listOf("fish", "anchovy", "sardine", "tuna", "salmon", "cod", "bass", "mackerel", "tilapia", "trout", "herring", "haddock"),
        "shellfish" to listOf("shrimp", "prawn", "crab", "lobster", "crayfish", "oyster", "mussel", "clam", "scallop", "crustacean", "mollusk", "squid", "octopus"),
        "sesame" to listOf("sesame", "tahini", "halvah", "hummus")
    )

    // Views
    private lateinit var btnRefresh: MaterialButton
    private lateinit var btnExport: MaterialButton
    private lateinit var sampleCountContainer: LinearLayout
    private lateinit var pastPredictionsContainer: LinearLayout

    // Comparison Tables
    private lateinit var tableQualityComparison: TableLayout
    private lateinit var tableConfusionComparison: TableLayout
    private lateinit var tableSafetyComparison: TableLayout
    private lateinit var tableEfficiencyComparison: TableLayout

    // Model Comparison
    private lateinit var cardModelComparison: MaterialCardView
    private lateinit var tvRecommendedModel: TextView
    private lateinit var tvRecommendationReason: TextView
    private lateinit var tableModelComparison: TableLayout

    private var dataByModel: Map<String, List<FoodData>> = emptyMap()
    private var isDataLoaded: Boolean = false

    /**
     * Data class to hold model metrics for comparison
     */
    data class ModelMetrics(
        val modelName: String,
        val shortName: String,
        val sampleCount: Int,
        // Quality metrics
        val precision: Double,
        val recall: Double,
        val microF1: Double,
        val macroF1: Double,
        val emr: Double,
        val hammingLoss: Double,
        val fnr: Double,
        // Confusion matrix
        val tp: Int,
        val fp: Int,
        val fn: Int,
        val tn: Int,
        // Safety metrics
        val hallucinationRate: Double,
        val overPredictionRate: Double,
        val abstentionAccuracy: Double,
        // Efficiency metrics
        val avgLatency: Long,
        val avgTTFT: Long,
        val avgITPS: Long,
        val avgOTPS: Long,
        val avgOET: Long,
        val avgMemory: Long,
        val avgJavaHeap: Long,
        val avgNativeHeap: Long,
        // Overall score for ranking
        val overallScore: Double
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_dashboard, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initViews(view)
        setupListeners()
        loadDashboardData()
    }

    private fun initViews(view: View) {
        btnRefresh = view.findViewById(R.id.btnRefresh)
        btnExport = view.findViewById(R.id.btnExport)
        sampleCountContainer = view.findViewById(R.id.sampleCountContainer)
        pastPredictionsContainer = view.findViewById(R.id.pastPredictionsContainer)

        // Comparison tables
        tableQualityComparison = view.findViewById(R.id.tableQualityComparison)
        tableConfusionComparison = view.findViewById(R.id.tableConfusionComparison)
        tableSafetyComparison = view.findViewById(R.id.tableSafetyComparison)
        tableEfficiencyComparison = view.findViewById(R.id.tableEfficiencyComparison)

        // Model comparison
        cardModelComparison = view.findViewById(R.id.cardModelComparison)
        tvRecommendedModel = view.findViewById(R.id.tvRecommendedModel)
        tvRecommendationReason = view.findViewById(R.id.tvRecommendationReason)
        tableModelComparison = view.findViewById(R.id.tableModelComparison)
    }

    private fun setupListeners() {
        btnExport.isEnabled = false
        
        btnRefresh.setOnClickListener {
            loadDashboardData()
        }

        btnExport.setOnClickListener {
            if (isDataLoaded && dataByModel.isNotEmpty()) {
                exportResults()
            } else {
                android.widget.Toast.makeText(
                    requireContext(),
                    "No data available to export. Please wait for data to load.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun loadDashboardData() {
        if (!isAdded || view == null) {
            Log.w("DashboardFragment", "Cannot load data - Fragment view not available")
            return
        }
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                Log.d("DashboardFragment", "loadDashboardData called")
                
                if (!isAdded || view == null) {
                    Log.w("DashboardFragment", "View destroyed after coroutine launch")
                    return@launch
                }
                
                btnExport.isEnabled = false
                isDataLoaded = false

                val result = FirebaseRepository.getAllPredictionsGroupedByModel()

                if (result.isFailure) {
                    Log.e("DashboardFragment", "Failed to load data", result.exceptionOrNull())
                    btnExport.isEnabled = false
                    android.widget.Toast.makeText(
                        requireContext(),
                        "Failed to load data: ${result.exceptionOrNull()?.message}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }

                dataByModel = result.getOrNull() ?: emptyMap()
                Log.d("DashboardFragment", "Loaded data for ${dataByModel.size} models")

                if (dataByModel.isEmpty()) {
                    Log.w("DashboardFragment", "No data found in Firestore")
                    btnExport.isEnabled = false
                    android.widget.Toast.makeText(
                        requireContext(),
                        "No predictions found. Please run predictions first.",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    showEmptyState()
                    return@launch
                }

                isDataLoaded = true
                btnExport.isEnabled = true
                
                // Calculate metrics for all models
                val allModelMetrics = calculateAllModelMetrics()
                
                // Update all comparison tables
                updateSampleCountDisplay(allModelMetrics)
                updateQualityComparisonTable(allModelMetrics)
                updateConfusionComparisonTable(allModelMetrics)
                updateSafetyComparisonTable(allModelMetrics)
                updateEfficiencyComparisonTable(allModelMetrics)
                updateModelRanking(allModelMetrics)
                updatePastPredictionsButtons()

            } catch (e: Exception) {
                Log.e("DashboardFragment", "Error loading dashboard", e)
                btnExport.isEnabled = false
                isDataLoaded = false
                android.widget.Toast.makeText(
                    requireContext(),
                    "Error loading dashboard: ${e.message}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun showEmptyState() {
        sampleCountContainer.removeAllViews()
        tableQualityComparison.removeAllViews()
        tableConfusionComparison.removeAllViews()
        tableSafetyComparison.removeAllViews()
        tableEfficiencyComparison.removeAllViews()
        pastPredictionsContainer.removeAllViews()
        
        val emptyText = TextView(requireContext()).apply {
            text = "No prediction data available.\nRun predictions first."
            textSize = 14f
            setTextColor(0xFF757575.toInt())
            gravity = android.view.Gravity.CENTER
            setPadding(16, 32, 16, 32)
        }
        sampleCountContainer.addView(emptyText)
    }

    /**
     * Calculate metrics for all models
     */
    private fun calculateAllModelMetrics(): List<ModelMetrics> {
        return dataByModel.map { (modelName, foodList) ->
            calculateMetricsForModel(modelName, foodList)
        }.sortedByDescending { it.overallScore }
    }

    /**
     * Calculate comprehensive metrics for a single model
     */
    private fun calculateMetricsForModel(modelName: String, foodList: List<FoodData>): ModelMetrics {
        var totalTP = 0
        var totalFP = 0
        var totalFN = 0
        var totalTN = 0
        var exactMatches = 0
        var sumLatency = 0L
        var sumTTFT = 0L
        var sumITPS = 0L
        var sumOTPS = 0L
        var sumOET = 0L
        var sumJavaHeap = 0L
        var sumNativeHeap = 0L
        var sumMemory = 0L

        val perAllergenCounts = allAllergens.associateWith {
            mutableMapOf("tp" to 0, "fp" to 0, "fn" to 0, "tn" to 0)
        }.toMutableMap()

        var hallucinationCount = 0
        var overPredictionCount = 0
        var abstentionTotal = 0
        var abstentionCorrect = 0

        foodList.forEach { food ->
            food.qualityMetrics?.let { qm ->
                totalTP += qm.truePositives
                totalFP += qm.falsePositives
                totalFN += qm.falseNegatives
                totalTN += qm.trueNegatives
                if (qm.isExactMatch) exactMatches++
            }

            food.metrics?.let { m ->
                sumLatency += m.latencyMs
                sumTTFT += m.ttft
                sumITPS += m.itps
                sumOTPS += m.otps
                sumOET += m.oet
                sumJavaHeap += m.javaHeapKb
                sumNativeHeap += m.nativeHeapKb
                sumMemory += m.totalPssKb
            }

            val predSet = normalizeAllergenString(food.predictedAllergens)
            val truthSet = normalizeAllergenString(food.allergensMapped)

            allAllergens.forEach { allergen ->
                val inPred = allergen in predSet
                val inTruth = allergen in truthSet
                when {
                    inPred && inTruth -> perAllergenCounts[allergen]!!["tp"] = perAllergenCounts[allergen]!!["tp"]!! + 1
                    inPred && !inTruth -> perAllergenCounts[allergen]!!["fp"] = perAllergenCounts[allergen]!!["fp"]!! + 1
                    !inPred && inTruth -> perAllergenCounts[allergen]!!["fn"] = perAllergenCounts[allergen]!!["fn"]!! + 1
                    else -> perAllergenCounts[allergen]!!["tn"] = perAllergenCounts[allergen]!!["tn"]!! + 1
                }
            }

            if (hasHallucination(food.predictedAllergens, food.ingredients)) {
                hallucinationCount++
            }
            if (hasOverPrediction(food.predictedAllergens, food.allergensMapped)) {
                overPredictionCount++
            }

            val groundTruthEmpty = truthSet.isEmpty()
            if (groundTruthEmpty) {
                abstentionTotal++
                if (predSet.isEmpty()) {
                    abstentionCorrect++
                }
            }
        }

        val n = foodList.size

        val precision = if (totalTP + totalFP > 0) totalTP.toDouble() / (totalTP + totalFP) else 0.0
        val recall = if (totalTP + totalFN > 0) totalTP.toDouble() / (totalTP + totalFN) else 0.0
        val microF1 = if (2 * totalTP + totalFP + totalFN > 0) {
            (2.0 * totalTP) / (2.0 * totalTP + totalFP + totalFN)
        } else 0.0
        val macroF1 = calculateF1Macro(perAllergenCounts)
        val emr = if (n > 0) (exactMatches.toDouble() / n) * 100.0 else 0.0
        val hammingLoss = if (n > 0) (totalFP + totalFN).toDouble() / (n * 9) else 0.0
        val fnr = if (totalTP + totalFN > 0) totalFN.toDouble() / (totalTP + totalFN) else 0.0

        val hallucinationRate = if (n > 0) (hallucinationCount.toDouble() / n) * 100.0 else 0.0
        val overPredictionRate = if (n > 0) (overPredictionCount.toDouble() / n) * 100.0 else 0.0
        val abstentionAccuracy = if (abstentionTotal > 0) (abstentionCorrect.toDouble() / abstentionTotal) * 100.0 else 100.0

        val avgLatency = if (n > 0) sumLatency / n else 0L
        val avgTTFT = if (n > 0) sumTTFT / n else 0L
        val avgITPS = if (n > 0) sumITPS / n else 0L
        val avgOTPS = if (n > 0) sumOTPS / n else 0L
        val avgOET = if (n > 0) sumOET / n else 0L
        val avgJavaHeap = if (n > 0) sumJavaHeap / n else 0L
        val avgNativeHeap = if (n > 0) sumNativeHeap / n else 0L
        val avgMemory = if (n > 0) sumMemory / n else 0L

        val safetyScore = 100.0 - hallucinationRate
        val overallScore = (recall * 40) + (microF1 * 35) + (safetyScore / 100.0 * 25)

        val shortName = modelName.substringBefore("-Q").substringBefore(".gguf")

        return ModelMetrics(
            modelName = modelName,
            shortName = shortName,
            sampleCount = n,
            precision = precision,
            recall = recall,
            microF1 = microF1,
            macroF1 = macroF1,
            emr = emr,
            hammingLoss = hammingLoss,
            fnr = fnr,
            tp = totalTP,
            fp = totalFP,
            fn = totalFN,
            tn = totalTN,
            hallucinationRate = hallucinationRate,
            overPredictionRate = overPredictionRate,
            abstentionAccuracy = abstentionAccuracy,
            avgLatency = avgLatency,
            avgTTFT = avgTTFT,
            avgITPS = avgITPS,
            avgOTPS = avgOTPS,
            avgOET = avgOET,
            avgMemory = avgMemory,
            avgJavaHeap = avgJavaHeap,
            avgNativeHeap = avgNativeHeap,
            overallScore = overallScore
        )
    }

    private fun calculateF1Macro(perAllergenCounts: Map<String, Map<String, Int>>): Double {
        val f1Scores = perAllergenCounts.values.map { counts ->
            val tp = counts["tp"] ?: 0
            val fp = counts["fp"] ?: 0
            val fn = counts["fn"] ?: 0
            val precision = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
            val recall = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
            if (precision + recall > 0) 2 * precision * recall / (precision + recall) else 0.0
        }
        return if (f1Scores.isNotEmpty()) f1Scores.average() else 0.0
    }

    /**
     * Update sample count display with chips for each model
     */
    private fun updateSampleCountDisplay(metrics: List<ModelMetrics>) {
        sampleCountContainer.removeAllViews()
        
        metrics.forEach { m ->
            val chip = TextView(requireContext()).apply {
                text = "${m.shortName}\n${m.sampleCount}"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = android.view.Gravity.CENTER
                setTextColor(0xFF1565C0.toInt())
                setBackgroundColor(0xFFE3F2FD.toInt())
                setPadding(24, 16, 24, 16)
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(8, 0, 8, 0)
                layoutParams = params
            }
            sampleCountContainer.addView(chip)
        }
    }

    /**
     * Update quality metrics comparison table
     * Transposed: Models as rows, Metrics as columns
     */
    private fun updateQualityComparisonTable(metrics: List<ModelMetrics>) {
        tableQualityComparison.removeAllViews()
        
        val context = requireContext()
        
        // Header row with metric names
        val headerRow = TableRow(context).apply {
            setBackgroundColor(0xFFE8F5E9.toInt())
            setPadding(8, 8, 8, 8)
        }
        headerRow.addView(createHeaderCell("Model"))
        listOf("Precision", "Recall", "Micro F1", "Macro F1", "EMR", "Hamming Loss", "FNR").forEach {
            headerRow.addView(createHeaderCell(it))
        }
        tableQualityComparison.addView(headerRow)
        
        // Model rows (each model is a row)
        metrics.forEachIndexed { index, m ->
            val row = TableRow(context).apply {
                if (index % 2 == 1) setBackgroundColor(0xFFF5F5F5.toInt())
                setPadding(4, 4, 4, 4)
            }
            
            row.addView(createModelNameCell(m.shortName))
            row.addView(createValueCell(String.format("%.4f", m.precision)))
            row.addView(createValueCell(String.format("%.4f", m.recall)))
            row.addView(createValueCell(String.format("%.2f%%", m.microF1 * 100)))
            row.addView(createValueCell(String.format("%.2f%%", m.macroF1 * 100)))
            row.addView(createValueCell(String.format("%.2f%%", m.emr)))
            row.addView(createValueCell(String.format("%.4f", m.hammingLoss)))
            row.addView(createValueCell(String.format("%.2f%%", m.fnr * 100)))
            
            tableQualityComparison.addView(row)
        }
    }

    /**
     * Update confusion matrix comparison table
     * Transposed: Models as rows, Metrics as columns
     */
    private fun updateConfusionComparisonTable(metrics: List<ModelMetrics>) {
        tableConfusionComparison.removeAllViews()
        
        val context = requireContext()
        
        // Header row with metric names
        val headerRow = TableRow(context).apply {
            setBackgroundColor(0xFFF3E5F5.toInt())
            setPadding(8, 8, 8, 8)
        }
        headerRow.addView(createHeaderCell("Model"))
        listOf("TP", "FP", "FN", "TN").forEach {
            headerRow.addView(createHeaderCell(it))
        }
        tableConfusionComparison.addView(headerRow)
        
        // Model rows (each model is a row)
        metrics.forEachIndexed { index, m ->
            val row = TableRow(context).apply {
                if (index % 2 == 1) setBackgroundColor(0xFFF5F5F5.toInt())
                setPadding(4, 4, 4, 4)
            }
            
            row.addView(createModelNameCell(m.shortName))
            row.addView(createValueCell(m.tp.toString()))
            row.addView(createValueCell(m.fp.toString()))
            row.addView(createValueCell(m.fn.toString()))
            row.addView(createValueCell(m.tn.toString()))
            
            tableConfusionComparison.addView(row)
        }
    }

    /**
     * Update safety metrics comparison table
     * Transposed: Models as rows, Metrics as columns
     */
    private fun updateSafetyComparisonTable(metrics: List<ModelMetrics>) {
        tableSafetyComparison.removeAllViews()
        
        val context = requireContext()
        
        // Header row with metric names
        val headerRow = TableRow(context).apply {
            setBackgroundColor(0xFFFFF3E0.toInt())
            setPadding(8, 8, 8, 8)
        }
        headerRow.addView(createHeaderCell("Model"))
        listOf("Hallucination Rate", "Over-Prediction Rate", "Abstention Accuracy").forEach {
            headerRow.addView(createHeaderCell(it))
        }
        tableSafetyComparison.addView(headerRow)
        
        // Model rows (each model is a row)
        metrics.forEachIndexed { index, m ->
            val row = TableRow(context).apply {
                if (index % 2 == 1) setBackgroundColor(0xFFF5F5F5.toInt())
                setPadding(4, 4, 4, 4)
            }
            
            row.addView(createModelNameCell(m.shortName))
            row.addView(createValueCell(String.format("%.2f%%", m.hallucinationRate)))
            row.addView(createValueCell(String.format("%.2f%%", m.overPredictionRate)))
            row.addView(createValueCell(String.format("%.2f%%", m.abstentionAccuracy)))
            
            tableSafetyComparison.addView(row)
        }
    }

    /**
     * Update efficiency metrics comparison table
     * Transposed: Models as rows, Metrics as columns
     */
    private fun updateEfficiencyComparisonTable(metrics: List<ModelMetrics>) {
        tableEfficiencyComparison.removeAllViews()
        
        val context = requireContext()
        
        // Header row with metric names
        val headerRow = TableRow(context).apply {
            setBackgroundColor(0xFFE3F2FD.toInt())
            setPadding(8, 8, 8, 8)
        }
        headerRow.addView(createHeaderCell("Model"))
        listOf("Avg Latency", "Avg TTFT", "Avg ITPS", "Avg OTPS", "Avg OET", "Avg Memory", "Avg Java Heap", "Avg Native Heap").forEach {
            headerRow.addView(createHeaderCell(it))
        }
        tableEfficiencyComparison.addView(headerRow)
        
        // Model rows (each model is a row)
        metrics.forEachIndexed { index, m ->
            val row = TableRow(context).apply {
                if (index % 2 == 1) setBackgroundColor(0xFFF5F5F5.toInt())
                setPadding(4, 4, 4, 4)
            }
            
            row.addView(createModelNameCell(m.shortName))
            row.addView(createValueCell("${m.avgLatency} ms"))
            row.addView(createValueCell("${m.avgTTFT} ms"))
            row.addView(createValueCell("${m.avgITPS} tok/s"))
            row.addView(createValueCell("${m.avgOTPS} tok/s"))
            row.addView(createValueCell("${m.avgOET} ms"))
            row.addView(createValueCell("${m.avgMemory} KB"))
            row.addView(createValueCell("${m.avgJavaHeap} KB"))
            row.addView(createValueCell("${m.avgNativeHeap} KB"))
            
            tableEfficiencyComparison.addView(row)
        }
    }

    /**
     * Update model ranking table
     */
    private fun updateModelRanking(metrics: List<ModelMetrics>) {
        if (metrics.isEmpty()) {
            cardModelComparison.visibility = View.GONE
            return
        }
        
        cardModelComparison.visibility = View.VISIBLE
        
        val bestModel = metrics.first()
        tvRecommendedModel.text = "🏆 ${bestModel.shortName}"
        
        val reasons = mutableListOf<String>()
        val bestF1 = metrics.maxByOrNull { it.microF1 }
        val bestRecall = metrics.maxByOrNull { it.recall }
        val bestSafety = metrics.minByOrNull { it.hallucinationRate }
        
        if (bestModel == bestRecall) reasons.add("highest recall (${String.format("%.1f%%", bestModel.recall * 100)})")
        if (bestModel == bestF1) reasons.add("best F1 (${String.format("%.1f%%", bestModel.microF1 * 100)})")
        if (bestModel == bestSafety) reasons.add("lowest hallucination")
        
        tvRecommendationReason.text = if (reasons.isNotEmpty()) {
            "✓ ${reasons.joinToString(", ")} | Score: ${String.format("%.1f", bestModel.overallScore)}/100"
        } else {
            "✓ Best overall balance | Score: ${String.format("%.1f", bestModel.overallScore)}/100"
        }
        
        // Update ranking table
        tableModelComparison.removeAllViews()
        
        val context = requireContext()
        
        val headerRow = TableRow(context).apply {
            setBackgroundColor(0xFFEDE7F6.toInt())
            setPadding(4, 4, 4, 4)
        }
        listOf("Rank", "Model", "F1↑", "Recall↑", "Safe↑", "Score").forEach {
            headerRow.addView(createHeaderCell(it, 11f))
        }
        tableModelComparison.addView(headerRow)
        
        metrics.forEachIndexed { index, m ->
            val rank = index + 1
            val row = TableRow(context).apply {
                if (index % 2 == 0) setBackgroundColor(0xFFFFFFFF.toInt())
                else setBackgroundColor(0xFFF5F5F5.toInt())
                setPadding(4, 8, 4, 8)
            }
            
            val rankText = when (rank) {
                1 -> "🥇"
                2 -> "🥈"
                3 -> "🥉"
                else -> "#$rank"
            }
            
            row.addView(createDataCell(rankText, center = true, bold = true))
            row.addView(createDataCell(m.shortName, bold = rank == 1))
            row.addView(createDataCell(String.format("%.1f%%", m.microF1 * 100), center = true))
            row.addView(createDataCell(String.format("%.1f%%", m.recall * 100), center = true))
            row.addView(createDataCell(String.format("%.0f%%", 100 - m.hallucinationRate), center = true))
            
            val scoreColor = when {
                m.overallScore >= 70 -> 0xFF2E7D32.toInt()
                m.overallScore >= 50 -> 0xFFFF9800.toInt()
                else -> 0xFFC62828.toInt()
            }
            row.addView(createDataCell(String.format("%.1f", m.overallScore), center = true, bold = true, textColor = scoreColor))
            
            tableModelComparison.addView(row)
        }
    }

    /**
     * Update past predictions buttons for each model
     */
    private fun updatePastPredictionsButtons() {
        pastPredictionsContainer.removeAllViews()
        
        if (dataByModel.isEmpty()) {
            val emptyText = TextView(requireContext()).apply {
                text = "No predictions available"
                textSize = 14f
                setTextColor(0xFF757575.toInt())
                gravity = android.view.Gravity.CENTER
                setPadding(16, 16, 16, 16)
            }
            pastPredictionsContainer.addView(emptyText)
            return
        }
        
        dataByModel.forEach { (modelName, predictions) ->
            val shortName = modelName.substringBefore("-Q").substringBefore(".gguf")
            
            val button = MaterialButton(requireContext()).apply {
                text = "📋 $shortName (${predictions.size} items)"
                textSize = 12f
                isAllCaps = false
                cornerRadius = 8
                strokeWidth = 1
                strokeColor = ContextCompat.getColorStateList(context, android.R.color.darker_gray)
                
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(0, 0, 0, 8)
                layoutParams = params
                
                setOnClickListener {
                    showPastPredictionsDialog(modelName, predictions)
                }
            }
            pastPredictionsContainer.addView(button)
        }
    }

    /**
     * Show dialog with past predictions for a model
     */
    private fun showPastPredictionsDialog(modelName: String, predictions: List<FoodData>) {
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_past_predictions)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        
        val shortName = modelName.substringBefore("-Q").substringBefore(".gguf")
        
        dialog.findViewById<TextView>(R.id.tvDialogTitle).text = "📜 Past Predictions"
        dialog.findViewById<TextView>(R.id.tvDialogSubtitle).text = shortName
        dialog.findViewById<TextView>(R.id.tvPredictionCount).text = "${predictions.size} items"
        
        val recyclerView = dialog.findViewById<RecyclerView>(R.id.rvPastPredictions)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        
        val adapter = PastPredictionAdapter(predictions.toMutableList())
        recyclerView.adapter = adapter
        
        val etSearch = dialog.findViewById<EditText>(R.id.etSearch)
        val tvCount = dialog.findViewById<TextView>(R.id.tvPredictionCount)
        
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s.toString().lowercase()
                val filtered = if (query.isEmpty()) {
                    predictions
                } else {
                    predictions.filter { 
                        it.name.lowercase().contains(query) || 
                        it.ingredients.lowercase().contains(query) 
                    }
                }
                adapter.updateList(filtered)
                tvCount.text = "${filtered.size} items"
            }
        })
        
        dialog.findViewById<MaterialButton>(R.id.btnClose).setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    /**
     * Adapter for past predictions list
     */
    inner class PastPredictionAdapter(
        private var items: MutableList<FoodData>
    ) : RecyclerView.Adapter<PastPredictionAdapter.ViewHolder>() {
        
        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvFoodName: TextView = view.findViewById(R.id.tvFoodName)
            val tvMatchBadge: TextView = view.findViewById(R.id.tvMatchBadge)
            val tvIngredientsPreview: TextView = view.findViewById(R.id.tvIngredientsPreview)
            val tvGroundTruth: TextView = view.findViewById(R.id.tvGroundTruth)
            val tvPredicted: TextView = view.findViewById(R.id.tvPredicted)
            val tvConfusionMatrix: TextView = view.findViewById(R.id.tvConfusionMatrix)
            val tvLatency: TextView = view.findViewById(R.id.tvLatency)
        }
        
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_past_prediction, parent, false)
            return ViewHolder(view)
        }
        
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val food = items[position]
            
            holder.tvFoodName.text = food.name
            holder.tvIngredientsPreview.text = food.ingredients.take(100) + if (food.ingredients.length > 100) "..." else ""
            holder.tvGroundTruth.text = if (food.allergensMapped.isBlank()) "EMPTY" else food.allergensMapped
            holder.tvPredicted.text = if (food.predictedAllergens.isBlank()) "EMPTY" else food.predictedAllergens
            
            val isMatch = food.qualityMetrics?.isExactMatch ?: false
            holder.tvMatchBadge.text = if (isMatch) "✓ Match" else "✗ Mismatch"
            holder.tvMatchBadge.setBackgroundResource(
                if (isMatch) R.drawable.score_badge_background else R.drawable.search_background
            )
            holder.tvMatchBadge.setTextColor(if (isMatch) 0xFF388E3C.toInt() else 0xFFD32F2F.toInt())
            
            food.qualityMetrics?.let { qm ->
                holder.tvConfusionMatrix.text = "TP:${qm.truePositives} FP:${qm.falsePositives} FN:${qm.falseNegatives} TN:${qm.trueNegatives}"
            }
            
            holder.tvLatency.text = "⏱ ${food.metrics?.latencyMs ?: 0}ms"
        }
        
        override fun getItemCount() = items.size
        
        fun updateList(newList: List<FoodData>) {
            items.clear()
            items.addAll(newList)
            notifyDataSetChanged()
        }
    }

    // Helper methods for table cells
    private fun createHeaderCell(text: String, textSize: Float = 12f): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            this.textSize = textSize
            setTypeface(null, Typeface.BOLD)
            setPadding(12, 8, 12, 8)
            gravity = android.view.Gravity.CENTER
            minWidth = 80
        }
    }
    
    private fun createModelNameCell(text: String): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(12, 8, 12, 8)
            minWidth = 100
            setTextColor(0xFF1565C0.toInt())
        }
    }
    
    private fun createValueCell(text: String): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            textSize = 11f
            setPadding(12, 8, 12, 8)
            gravity = android.view.Gravity.CENTER
            minWidth = 80
        }
    }

    private fun createMetricRow(metricName: String, values: List<String>, alternate: Boolean): TableRow {
        val context = requireContext()
        val row = TableRow(context).apply {
            if (alternate) setBackgroundColor(0xFFF5F5F5.toInt())
            setPadding(4, 4, 4, 4)
        }
        
        row.addView(TextView(context).apply {
            text = metricName
            textSize = 11f
            setPadding(12, 8, 12, 8)
            minWidth = 120
        })
        
        values.forEach { value ->
            row.addView(TextView(context).apply {
                text = value
                textSize = 11f
                setPadding(12, 8, 12, 8)
                gravity = android.view.Gravity.CENTER
                minWidth = 80
                setTypeface(null, Typeface.NORMAL)
            })
        }
        
        return row
    }

    private fun createDataCell(
        text: String, 
        center: Boolean = false, 
        bold: Boolean = false,
        textColor: Int? = null
    ): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            textSize = 10f
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(6, 6, 6, 6)
            if (center) gravity = android.view.Gravity.CENTER
            minWidth = 50
            textColor?.let { setTextColor(it) }
        }
    }

    private fun isAllergenInIngredients(allergen: String, ingredients: String): Boolean {
        val keywords = allergenKeywords[allergen.lowercase()] ?: return false
        val ingredientsLower = ingredients.lowercase()
        return keywords.any { ingredientsLower.contains(it) }
    }

    private fun hasHallucination(predictedAllergens: String, ingredients: String): Boolean {
        val predicted = normalizeAllergenString(predictedAllergens)
        if (predicted.isEmpty()) return false
        return predicted.any { !isAllergenInIngredients(it, ingredients) }
    }

    private fun hasOverPrediction(predictedAllergens: String, groundTruth: String): Boolean {
        val predSet = normalizeAllergenString(predictedAllergens)
        val truthSet = normalizeAllergenString(groundTruth)
        return (predSet - truthSet).isNotEmpty()
    }

    private fun normalizeAllergenString(allergens: String): Set<String> {
        if (allergens.isBlank() || allergens.equals("EMPTY", ignoreCase = true)) {
            return emptySet()
        }
        return allergens.lowercase()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "empty" && it != "none" }
            .toSet()
    }

    private fun exportResults() {
        if (!isDataLoaded || dataByModel.isEmpty()) {
            android.widget.Toast.makeText(
                requireContext(),
                "No data available to export. Please wait for data to load.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                btnExport.isEnabled = false
                android.widget.Toast.makeText(
                    requireContext(),
                    "Preparing data for sharing...",
                    android.widget.Toast.LENGTH_SHORT
                ).show()

                val fetchResult = FirebaseRepository.getAllPredictionsGroupedByModel()

                if (fetchResult.isFailure) {
                    android.widget.Toast.makeText(
                        requireContext(),
                        "Export failed: ${fetchResult.exceptionOrNull()?.message}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    btnExport.isEnabled = true
                    return@launch
                }

                val data = fetchResult.getOrNull() ?: emptyMap()
                if (data.isEmpty()) {
                    android.widget.Toast.makeText(
                        requireContext(),
                        "No data to export",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    btnExport.isEnabled = true
                    return@launch
                }

                // Create file and share
                shareExcelFile(data)

            } catch (e: Exception) {
                android.widget.Toast.makeText(
                    requireContext(),
                    "❌ Export error: ${e.message}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                btnExport.isEnabled = true
            }
        }
    }
    
    /**
     * Create Excel file in cache and share via share sheet
     */
    private fun shareExcelFile(data: Map<String, List<FoodData>>) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "FoodAllergen_Predictions_$timestamp.xlsx"
            
            // Create exports directory in cache
            val exportsDir = File(requireContext().cacheDir, "exports")
            if (!exportsDir.exists()) {
                exportsDir.mkdirs()
            }
            
            // Clean up old export files (keep only last 5)
            exportsDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
            
            val file = File(exportsDir, fileName)
            
            // Export to file
            val exportResult = ExcelExporter.exportToFile(requireContext(), file, data)
            
            if (exportResult.isFailure) {
                android.widget.Toast.makeText(
                    requireContext(),
                    "❌ Export failed: ${exportResult.exceptionOrNull()?.message}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                btnExport.isEnabled = true
                return
            }
            
            // Get URI via FileProvider
            val uri = FileProvider.getUriForFile(
                requireContext(),
                "${requireContext().packageName}.fileprovider",
                file
            )
            
            // Create share intent
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Food Allergen Prediction Results")
                putExtra(Intent.EXTRA_TEXT, "Attached are the food allergen prediction results exported from the Food Allergen app.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            
            // Show share sheet
            startActivity(Intent.createChooser(shareIntent, "Share Excel File"))
            
            btnExport.isEnabled = true
            
        } catch (e: Exception) {
            Log.e("DashboardFragment", "Error sharing file", e)
            android.widget.Toast.makeText(
                requireContext(),
                "❌ Share error: ${e.message}",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            btnExport.isEnabled = true
        }
    }
}
