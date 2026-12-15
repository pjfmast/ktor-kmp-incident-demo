-- Incidents that are RESOLVED but have no completed_at (the demo data created them that way) are
-- left out of the average resolution time. Their last change is the best known moment of
-- resolving, so use that. Incidents resolved through the app always got a completed_at.
UPDATE incidents
SET completed_at = updated_at
WHERE status = 'RESOLVED'
  AND completed_at IS NULL;
