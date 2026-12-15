-- Incidents that are RESOLVED but have no completed_at (the demo data created them that way) are
-- left out of the average resolution time. Their last change is the best known moment of
-- resolving, so use that. Incidents resolved through the app always got a completed_at.
UPDATE INCIDENTS
SET COMPLETED_AT = UPDATED_AT
WHERE STATUS = 'RESOLVED'
  AND COMPLETED_AT IS NULL;
