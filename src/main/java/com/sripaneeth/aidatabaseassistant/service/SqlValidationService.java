package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import com.sripaneeth.aidatabaseassistant.dto.SchemaDefinition;
import com.sripaneeth.aidatabaseassistant.dto.ValidationResult;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.*;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.*;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.*;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SqlValidationService {

    public boolean isValidSelectQuery(String sql, String schema) {
        return isValidSelectQuery(sql, null, null);
    }

    public boolean isValidSelectQuery(String sql, QueryPlan approvedPlan, SchemaDefinition schema) {
        return validate(sql, approvedPlan, schema).isValid();
    }

    public ValidationResult validate(String sql, QueryPlan approvedPlan, SchemaDefinition schema) {
        if (sql == null || sql.isBlank()) {
            return ValidationResult.invalid("SQL query is empty.");
        }

        if (schema == null || schema.getTables() == null) {
            return ValidationResult.invalid("Database schema is required for validation.");
        }

        if (approvedPlan == null || approvedPlan.getTables() == null) {
            return ValidationResult.invalid("Approved QueryPlan is required for validation.");
        }

        String cleanedSql = cleanSqlString(sql);

        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(cleanedSql);
        } catch (JSQLParserException e) {
            return ValidationResult.invalid("Failed to parse SQL: " + e.getMessage());
        }

        if (statements == null || statements.getStatements() == null || statements.getStatements().isEmpty()) {
            return ValidationResult.invalid("SQL query is empty or invalid.");
        }

        if (statements.getStatements().size() > 1) {
            return ValidationResult.invalid("Multiple SQL statements are not permitted.");
        }

        Statement statement = statements.getStatements().get(0);
        if (!(statement instanceof Select select)) {
            return ValidationResult.invalid("Only SELECT statements are permitted.");
        }

        PlainSelect plainSelect;
        try {
            plainSelect = select.getPlainSelect();
        } catch (Exception e) {
            return ValidationResult.invalid("Complex set/UNION operations are not supported in V2.");
        }

        if (plainSelect == null) {
            return ValidationResult.invalid("Complex set/UNION operations are not supported in V2.");
        }

        Map<String, String> schemaTableMap = new HashMap<>();
        Map<String, Set<String>> schemaColumnsMap = new HashMap<>();

        for (Map.Entry<String, Set<String>> entry : schema.getTables().entrySet()) {
            String canonTable = entry.getKey();
            if (canonTable == null) continue;
            String lowerTable = canonTable.trim().toLowerCase();
            schemaTableMap.put(lowerTable, canonTable.trim());

            Set<String> lowerCols = new HashSet<>();
            if (entry.getValue() != null) {
                for (String col : entry.getValue()) {
                    if (col != null) {
                        lowerCols.add(col.trim().toLowerCase());
                    }
                }
            }
            schemaColumnsMap.put(lowerTable, lowerCols);
        }

        Set<String> approvedPlanTablesLower = new HashSet<>();
        for (String t : approvedPlan.getTables()) {
            if (t != null) {
                approvedPlanTablesLower.add(t.trim().toLowerCase());
            }
        }

        Map<String, String> outerAliasScope = new HashMap<>();
        return validatePlainSelect(plainSelect, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, outerAliasScope);
    }

    private ValidationResult validatePlainSelect(
            PlainSelect plainSelect,
            QueryPlan approvedPlan,
            Map<String, String> schemaTableMap,
            Map<String, Set<String>> schemaColumnsMap,
            Set<String> approvedPlanTablesLower,
            Map<String, String> outerAliasScope
    ) {
        Map<String, String> localAliasMap = new HashMap<>(outerAliasScope);
        Set<String> localUsedTables = new HashSet<>();

        FromItem fromItem = plainSelect.getFromItem();
        if (fromItem instanceof Table fromTable) {
            String rawTableName = stripQuotes(fromTable.getName());
            String lowerTableName = rawTableName.toLowerCase();
            if (!schemaTableMap.containsKey(lowerTableName)) {
                return ValidationResult.invalid("Table '" + rawTableName + "' does not exist in schema.");
            }
            String canonicalTable = schemaTableMap.get(lowerTableName);
            localUsedTables.add(canonicalTable);
            localAliasMap.put(lowerTableName, canonicalTable);
            if (fromTable.getAlias() != null && fromTable.getAlias().getName() != null) {
                String alias = stripQuotes(fromTable.getAlias().getName()).toLowerCase();
                localAliasMap.put(alias, canonicalTable);
            }
        } else if (fromItem instanceof ParenthesedSelect subSelect) {
            PlainSelect nestedPs = subSelect.getPlainSelect();
            if (nestedPs == null) {
                return ValidationResult.invalid("Complex set/UNION operations are not supported in subqueries.");
            }
            ValidationResult subRes = validatePlainSelect(nestedPs, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!subRes.isValid()) return subRes;
        } else if (fromItem != null) {
            return ValidationResult.invalid("Unsupported FROM clause construct.");
        } else {
            return ValidationResult.invalid("SQL query has no FROM clause.");
        }

        List<Join> joins = plainSelect.getJoins();
        if (joins != null) {
            for (Join join : joins) {
                if (join.isCross()) return ValidationResult.invalid("CROSS JOIN is not permitted.");
                if (join.isSimple()) return ValidationResult.invalid("Comma-separated joins are not permitted; use explicit JOIN ... ON.");
                FromItem rightItem = join.getRightItem();
                if (rightItem instanceof Table joinTable) {
                    String rawTableName = stripQuotes(joinTable.getName());
                    String lowerTableName = rawTableName.toLowerCase();
                    if (!schemaTableMap.containsKey(lowerTableName)) {
                        return ValidationResult.invalid("Joined table '" + rawTableName + "' does not exist in schema.");
                    }
                    String canonicalTable = schemaTableMap.get(lowerTableName);
                    localUsedTables.add(canonicalTable);
                    localAliasMap.put(lowerTableName, canonicalTable);
                    if (joinTable.getAlias() != null && joinTable.getAlias().getName() != null) {
                        String alias = stripQuotes(joinTable.getAlias().getName()).toLowerCase();
                        localAliasMap.put(alias, canonicalTable);
                    }
                } else if (rightItem instanceof ParenthesedSelect subSelect) {
                    PlainSelect nestedPs = subSelect.getPlainSelect();
                    if (nestedPs == null) return ValidationResult.invalid("Complex set/UNION operations are not supported in joined subqueries.");
                    ValidationResult subRes = validatePlainSelect(nestedPs, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                    if (!subRes.isValid()) return subRes;
                } else {
                    return ValidationResult.invalid("Unsupported JOIN construct.");
                }
            }
        }

        for (String usedTable : localUsedTables) {
            if (!approvedPlanTablesLower.contains(usedTable.toLowerCase())) {
                return ValidationResult.invalid("SQL references table '" + usedTable + "' which is not in the approved QueryPlan.");
            }
        }

        if (joins != null) {
            for (Join join : joins) {
                Collection<Expression> onExpressions = join.getOnExpressions();
                if (onExpressions == null || onExpressions.isEmpty()) {
                    return ValidationResult.invalid("JOIN must have an ON condition.");
                }
                ValidationResult joinValidation = validateJoinClause(onExpressions, localAliasMap, approvedPlan, schemaColumnsMap);
                if (!joinValidation.isValid()) return joinValidation;
            }
        }

        List<Column> columns = new ArrayList<>();
        if (plainSelect.getSelectItems() != null) {
            for (SelectItem<?> item : plainSelect.getSelectItems()) {
                String itemStr = item.toString().trim();
                if (itemStr.contains(".*")) {
                    String qualifier = itemStr.substring(0, itemStr.indexOf(".*")).trim().toLowerCase();
                    qualifier = stripQuotes(qualifier);
                    if (!localAliasMap.containsKey(qualifier)) {
                        return ValidationResult.invalid("Unknown table/alias prefix '" + qualifier + "' in SELECT clause.");
                    }
                } else if (item.getExpression() != null) {
                    if (item.getExpression() instanceof AllTableColumns allTableCols) {
                        String qualifier = stripQuotes(allTableCols.getTable().getName()).toLowerCase();
                        if (!localAliasMap.containsKey(qualifier)) {
                            return ValidationResult.invalid("Unknown table/alias prefix '" + qualifier + "' in SELECT clause.");
                        }
                    } else {
                        ValidationResult exprRes = extractColumnsAndValidateSubqueries(item.getExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                        if (!exprRes.isValid()) return exprRes;
                    }
                }
            }
        }

        if (plainSelect.getWhere() != null) {
            ValidationResult exprRes = extractColumnsAndValidateSubqueries(plainSelect.getWhere(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!exprRes.isValid()) return exprRes;
        }

        if (plainSelect.getGroupBy() != null && plainSelect.getGroupBy().getGroupByExpressionList() != null) {
            for (Object item : plainSelect.getGroupBy().getGroupByExpressionList()) {
                if (item instanceof Expression gbExpr) {
                    ValidationResult exprRes = extractColumnsAndValidateSubqueries(gbExpr, columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                    if (!exprRes.isValid()) return exprRes;
                }
            }
        }

        if (plainSelect.getHaving() != null) {
            ValidationResult exprRes = extractColumnsAndValidateSubqueries(plainSelect.getHaving(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!exprRes.isValid()) return exprRes;
        }

        if (plainSelect.getOrderByElements() != null) {
            for (OrderByElement orderBy : plainSelect.getOrderByElements()) {
                if (orderBy.getExpression() != null) {
                    ValidationResult exprRes = extractColumnsAndValidateSubqueries(orderBy.getExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                    if (!exprRes.isValid()) return exprRes;
                }
            }
        }

        for (Column col : columns) {
            String colName = stripQuotes(col.getColumnName());
            if (colName.equals("*")) {
                if (col.getTable() != null && col.getTable().getName() != null) {
                    String qualifier = stripQuotes(col.getTable().getName()).toLowerCase();
                    if (!localAliasMap.containsKey(qualifier)) {
                        return ValidationResult.invalid("Unknown table/alias prefix '" + qualifier + "' in SELECT clause.");
                    }
                }
                continue;
            }
            String colNameLower = colName.toLowerCase();
            if (col.getTable() != null && col.getTable().getName() != null) {
                String qualifier = stripQuotes(col.getTable().getName()).toLowerCase();
                String targetTable = localAliasMap.get(qualifier);
                if (targetTable == null) {
                    return ValidationResult.invalid("Unknown table/alias prefix '" + qualifier + "' for column '" + colName + "'.");
                }
                Set<String> tableCols = schemaColumnsMap.get(targetTable.toLowerCase());
                if (tableCols == null || !tableCols.contains(colNameLower)) {
                    return ValidationResult.invalid("Column '" + colName + "' does not exist in table '" + targetTable + "'.");
                }
            } else {
                List<String> matchingTables = new ArrayList<>();
                for (String baseTable : localUsedTables) {
                    Set<String> tableCols = schemaColumnsMap.get(baseTable.toLowerCase());
                    if (tableCols != null && tableCols.contains(colNameLower)) {
                        matchingTables.add(baseTable);
                    }
                }
                if (matchingTables.isEmpty()) {
                    return ValidationResult.invalid("Column '" + colName + "' does not exist in any tables used in the query (" + String.join(", ", localUsedTables) + ").");
                }
                if (matchingTables.size() > 1) {
                    return ValidationResult.invalid("Ambiguous column '" + colName + "' exists in multiple tables (" + String.join(", ", matchingTables) + "). Please qualify with table name or alias.");
                }
            }
        }
        return ValidationResult.valid();
    }

    private ValidationResult validateJoinClause(
            Collection<Expression> onExpressions,
            Map<String, String> aliasToTableMap,
            QueryPlan approvedPlan,
            Map<String, Set<String>> schemaColumnsMap
    ) {
        List<Expression> predicates = new ArrayList<>();
        for (Expression expr : onExpressions) {
            try {
                decomposeAndPredicates(expr, predicates);
            } catch (UnsupportedOperationException e) {
                return ValidationResult.invalid(e.getMessage());
            }
        }
        int validRelationshipCount = 0;
        for (Expression pred : predicates) {
            if (pred instanceof EqualsTo equalsTo) {
                Expression left = equalsTo.getLeftExpression();
                Expression right = equalsTo.getRightExpression();
                if (left instanceof Column leftCol && right instanceof Column rightCol) {
                    String leftQualifier = leftCol.getTable() != null && leftCol.getTable().getName() != null ?
                            stripQuotes(leftCol.getTable().getName()).toLowerCase() : null;
                    String rightQualifier = rightCol.getTable() != null && rightCol.getTable().getName() != null ?
                            stripQuotes(rightCol.getTable().getName()).toLowerCase() : null;
                    if (leftQualifier == null || rightQualifier == null) {
                        return ValidationResult.invalid("JOIN ON condition column references must be qualified: " + pred);
                    }
                    String leftTable = aliasToTableMap.get(leftQualifier);
                    String rightTable = aliasToTableMap.get(rightQualifier);
                    if (leftTable == null || rightTable == null) {
                        return ValidationResult.invalid("Unknown table/alias prefix in JOIN ON condition: " + pred);
                    }
                    if (!leftQualifier.equalsIgnoreCase(rightQualifier)) {
                        String leftColName = stripQuotes(leftCol.getColumnName());
                        String rightColName = stripQuotes(rightCol.getColumnName());
                        RelationshipDTO rel = new RelationshipDTO(leftTable, leftColName, rightTable, rightColName);
                        boolean matched = false;
                        if (approvedPlan.getRelationships() != null) {
                            for (RelationshipDTO planRel : approvedPlan.getRelationships()) {
                                if (matches(rel, planRel) || matchesReverse(rel, planRel)) {
                                    matched = true;
                                    break;
                                }
                            }
                        }
                        if (!matched) {
                            return ValidationResult.invalid("JOIN condition '" + leftTable + "." + leftColName + " = " + rightTable + "." + rightColName + "' does not match any approved QueryPlan relationship.");
                        }
                        validRelationshipCount++;
                    } else {
                        List<Column> intraCols = new ArrayList<>();
                        extractColumns(pred, intraCols);
                        for (Column c : intraCols) {
                            String colName = stripQuotes(c.getColumnName());
                            String qual = stripQuotes(c.getTable().getName()).toLowerCase();
                            String tbl = aliasToTableMap.get(qual);
                            Set<String> cols = schemaColumnsMap.get(tbl.toLowerCase());
                            if (cols == null || !cols.contains(colName.toLowerCase())) {
                                return ValidationResult.invalid("Column '" + colName + "' does not exist in table '" + tbl + "'.");
                            }
                        }
                    }
                } else {
                    List<Column> filterCols = new ArrayList<>();
                    extractColumns(pred, filterCols);
                    for (Column c : filterCols) {
                        if (c.getTable() != null && c.getTable().getName() != null) {
                            String qual = stripQuotes(c.getTable().getName()).toLowerCase();
                            String tbl = aliasToTableMap.get(qual);
                            if (tbl == null) {
                                return ValidationResult.invalid("Unknown table/alias prefix '" + qual + "' in JOIN predicate: " + pred);
                            }
                            Set<String> cols = schemaColumnsMap.get(tbl.toLowerCase());
                            String colName = stripQuotes(c.getColumnName());
                            if (cols == null || !cols.contains(colName.toLowerCase())) {
                                return ValidationResult.invalid("Column '" + colName + "' does not exist in table '" + tbl + "'.");
                            }
                        }
                    }
                }
            } else if (pred instanceof BinaryExpression || pred instanceof IsNullExpression || pred instanceof InExpression || pred instanceof Between || pred instanceof LikeExpression) {
                List<Column> filterCols = new ArrayList<>();
                extractColumns(pred, filterCols);
                for (Column c : filterCols) {
                    if (c.getTable() != null && c.getTable().getName() != null) {
                        String qual = stripQuotes(c.getTable().getName()).toLowerCase();
                        String tbl = aliasToTableMap.get(qual);
                        if (tbl == null) {
                            return ValidationResult.invalid("Unknown table/alias prefix '" + qual + "' in JOIN predicate: " + pred);
                        }
                        Set<String> cols = schemaColumnsMap.get(tbl.toLowerCase());
                        String colName = stripQuotes(c.getColumnName());
                        if (cols == null || !cols.contains(colName.toLowerCase())) {
                            return ValidationResult.invalid("Column '" + colName + "' does not exist in table '" + tbl + "'.");
                        }
                    }
                }
            } else if (pred instanceof LongValue || pred instanceof StringValue || pred instanceof DoubleValue || pred instanceof NullValue) {
                // Constant literal predicate
            } else {
                return ValidationResult.invalid("Unsupported expression in JOIN ON condition: " + pred);
            }
        }
        if (validRelationshipCount == 0) {
            return ValidationResult.invalid("JOIN between tables must specify at least one approved relationship equality in ON clause (e.g., tableA.fk = tableB.pk).");
        }
        return ValidationResult.valid();
    }

    private void decomposeAndPredicates(
            Expression expr,
            List<Expression> predicates
    ) {
        if (expr == null) {
            return;
        }

        if (containsOrExpression(expr)) {
            throw new UnsupportedOperationException(
                    "Complex OR expressions in JOIN ON are not supported in V2."
            );
        }

        if (expr instanceof AndExpression andExpression) {

            decomposeAndPredicates(
                    andExpression.getLeftExpression(),
                    predicates
            );

            decomposeAndPredicates(
                    andExpression.getRightExpression(),
                    predicates
            );

            return;
        }

        predicates.add(expr);
    }

    private boolean containsOrExpression(Expression expr) {
        if (expr == null) return false;
        if (expr instanceof OrExpression) return true;
        if (expr.toString().toUpperCase().matches("(?s).*\\bOR\\b.*")) return true;
        if (expr instanceof BinaryExpression binaryExpression) {
            return containsOrExpression(binaryExpression.getLeftExpression()) || containsOrExpression(binaryExpression.getRightExpression());
        }
        return false;
    }

    private ValidationResult extractColumnsAndValidateSubqueries(
            Expression expr,
            List<Column> columns,
            QueryPlan approvedPlan,
            Map<String, String> schemaTableMap,
            Map<String, Set<String>> schemaColumnsMap,
            Set<String> approvedPlanTablesLower,
            Map<String, String> localAliasMap
    ) {
        if (expr == null) return ValidationResult.valid();
        if (expr instanceof Column col) {
            columns.add(col);
        } else if (expr instanceof ParenthesedSelect subSelect) {
            PlainSelect nestedPs = subSelect.getPlainSelect();
            if (nestedPs == null) {
                return ValidationResult.invalid("Complex set/UNION operations are not supported in subqueries.");
            }
            return validatePlainSelect(nestedPs, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof ExistsExpression existsExpr) {
            Expression right = existsExpr.getRightExpression();
            if (right instanceof ParenthesedSelect subSelect) {
                PlainSelect nestedPs = subSelect.getPlainSelect();
                if (nestedPs == null) {
                    return ValidationResult.invalid("Complex set/UNION operations are not supported in EXISTS subqueries.");
                }
                return validatePlainSelect(nestedPs, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            }
        } else if (expr instanceof InExpression inExpr) {
            ValidationResult leftRes = extractColumnsAndValidateSubqueries(inExpr.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!leftRes.isValid()) return leftRes;
            Expression right = inExpr.getRightExpression();
            if (right instanceof ParenthesedSelect subSelect) {
                PlainSelect nestedPs = subSelect.getPlainSelect();
                if (nestedPs == null) {
                    return ValidationResult.invalid("Complex set/UNION operations are not supported in IN subqueries.");
                }
                return validatePlainSelect(nestedPs, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            }
        } else if (expr instanceof BinaryExpression binExpr) {
            ValidationResult leftRes = extractColumnsAndValidateSubqueries(binExpr.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!leftRes.isValid()) return leftRes;
            return extractColumnsAndValidateSubqueries(binExpr.getRightExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr.getClass().getSimpleName().contains("Parenthes")) {
            if (expr instanceof BinaryExpression bin) {
                ValidationResult leftRes = extractColumnsAndValidateSubqueries(bin.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                if (!leftRes.isValid()) return leftRes;
                return extractColumnsAndValidateSubqueries(bin.getRightExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            }
        } else if (expr instanceof Function func) {
            if (func.getParameters() != null) {
                for (Object param : func.getParameters()) {
                    if (param instanceof Expression paramExpr) {
                        ValidationResult paramRes = extractColumnsAndValidateSubqueries(paramExpr, columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                        if (!paramRes.isValid()) return paramRes;
                    }
                }
            }
        } else if (expr instanceof Between between) {
            ValidationResult r1 = extractColumnsAndValidateSubqueries(between.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!r1.isValid()) return r1;
            ValidationResult r2 = extractColumnsAndValidateSubqueries(between.getBetweenExpressionStart(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!r2.isValid()) return r2;
            return extractColumnsAndValidateSubqueries(between.getBetweenExpressionEnd(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof IsNullExpression isNull) {
            return extractColumnsAndValidateSubqueries(isNull.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof LikeExpression likeExpr) {
            ValidationResult r1 = extractColumnsAndValidateSubqueries(likeExpr.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!r1.isValid()) return r1;
            return extractColumnsAndValidateSubqueries(likeExpr.getRightExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof SignedExpression signedExpr) {
            return extractColumnsAndValidateSubqueries(signedExpr.getExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof CastExpression castExpr) {
            return extractColumnsAndValidateSubqueries(castExpr.getLeftExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
        } else if (expr instanceof CaseExpression caseExpr) {
            ValidationResult r1 = extractColumnsAndValidateSubqueries(caseExpr.getSwitchExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!r1.isValid()) return r1;
            ValidationResult r2 = extractColumnsAndValidateSubqueries(caseExpr.getElseExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
            if (!r2.isValid()) return r2;
            if (caseExpr.getWhenClauses() != null) {
                for (Object wc : caseExpr.getWhenClauses()) {
                    if (wc instanceof WhenClause whenClause) {
                        ValidationResult w1 = extractColumnsAndValidateSubqueries(whenClause.getWhenExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                        if (!w1.isValid()) return w1;
                        ValidationResult w2 = extractColumnsAndValidateSubqueries(whenClause.getThenExpression(), columns, approvedPlan, schemaTableMap, schemaColumnsMap, approvedPlanTablesLower, localAliasMap);
                        if (!w2.isValid()) return w2;
                    }
                }
            }
        }
        return ValidationResult.valid();
    }

    private void extractColumns(Expression expr, List<Column> columns) {
        if (expr == null) return;
        if (expr instanceof Column col) {
            columns.add(col);
        } else if (expr instanceof BinaryExpression binExpr) {
            extractColumns(binExpr.getLeftExpression(), columns);
            extractColumns(binExpr.getRightExpression(), columns);
        } else if (expr.getClass().getSimpleName().contains("Parenthes")) {
            if (expr instanceof BinaryExpression bin) {
                extractColumns(bin.getLeftExpression(), columns);
                extractColumns(bin.getRightExpression(), columns);
            }
        } else if (expr instanceof Function func) {
            if (func.getParameters() != null) {
                for (Object param : func.getParameters()) {
                    if (param instanceof Expression paramExpr) {
                        extractColumns(paramExpr, columns);
                    }
                }
            }
        } else if (expr instanceof Between between) {
            extractColumns(between.getLeftExpression(), columns);
            extractColumns(between.getBetweenExpressionStart(), columns);
            extractColumns(between.getBetweenExpressionEnd(), columns);
        } else if (expr instanceof IsNullExpression isNull) {
            extractColumns(isNull.getLeftExpression(), columns);
        } else if (expr instanceof InExpression inExpr) {
            extractColumns(inExpr.getLeftExpression(), columns);
        } else if (expr instanceof LikeExpression likeExpr) {
            extractColumns(likeExpr.getLeftExpression(), columns);
            extractColumns(likeExpr.getRightExpression(), columns);
        }
    }
    private boolean matches(RelationshipDTO r1, RelationshipDTO r2) {
        if (r1 == null || r2 == null) return false;
        return equalsIgnoreCase(r1.getSourceTable(), r2.getSourceTable()) &&
               equalsIgnoreCase(r1.getSourceColumn(), r2.getSourceColumn()) &&
               equalsIgnoreCase(r1.getTargetTable(), r2.getTargetTable()) &&
               equalsIgnoreCase(r1.getTargetColumn(), r2.getTargetColumn());
    }

    private boolean matchesReverse(RelationshipDTO r1, RelationshipDTO r2) {
        if (r1 == null || r2 == null) return false;
        return equalsIgnoreCase(r1.getSourceTable(), r2.getTargetTable()) &&
               equalsIgnoreCase(r1.getSourceColumn(), r2.getTargetColumn()) &&
               equalsIgnoreCase(r1.getTargetTable(), r2.getSourceTable()) &&
               equalsIgnoreCase(r1.getTargetColumn(), r2.getSourceColumn());
    }

    private boolean equalsIgnoreCase(String s1, String s2) {
        if (s1 == null || s2 == null) return false;
        return s1.trim().equalsIgnoreCase(s2.trim());
    }

    private String stripQuotes(String name) {
        if (name == null) return null;
        return name.replace("`", "").replace("\"", "").replace("'", "").trim();
    }

    private String cleanSqlString(String sql) {
        String cleaned = sql.trim();
        if (cleaned.startsWith("```sql")) {
            cleaned = cleaned.substring(6);
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3);
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }
        return cleaned.trim();
    }
}
